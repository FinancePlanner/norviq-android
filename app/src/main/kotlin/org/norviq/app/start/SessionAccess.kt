package org.norviq.app.start

import android.util.Log
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.getAndUpdate
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.merge
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import org.norviq.app.SessionNotice
import org.norviq.app.di.AppScope
import org.norviq.core.data.auth.SignOutUseCase
import org.norviq.core.datastore.SessionMonitor
import org.norviq.core.datastore.SessionState
import org.norviq.core.network.SessionEvents
import org.norviq.core.network.SessionTokens
import org.norviq.core.network.TokenStore

/** Nobody waits longer than this for the store. A Keystore that hangs may do so until the phone is restarted. */
private const val MAX_WAIT_MILLIS = 15_000L

/**
 * How far the app is with reading the saved session. [hasFailed] also stands for a read that took too long, and stays
 * until the next one. Once the session is known, however late, it no longer matters.
 */
internal data class Reading(val isRunning: Boolean, val hasFailed: Boolean)

/**
 * Who is signed in, whether that is about to end, and the visit to the signed-out screens. Together, so that no screen
 * sees the one without the other.
 */
internal data class CurrentSession(val state: SessionState, val isEnding: Boolean, val visit: String)

/** How signing out went, and what had to be done after it. */
internal enum class SignOut {
    /** As far as anybody knows. A store that is slow can still end the session later. */
    FAILED,
    DONE,

    /** Signed out, but what had to be done after it has failed or took too long. */
    FOLLOW_UP_FAILED
}

/** The saved session, as the app starts with it and as the screens follow it. */
@Singleton
internal class SessionAccess @Inject constructor(
    private val store: TokenStore,
    private val monitor: SessionMonitor,
    events: SessionEvents,
    private val beforeSignOut: BeforeSignOut,
    val notices: SessionNotices,
    @param:AppScope private val scope: CoroutineScope
) {
    private val progress = MutableStateFlow(Reading(isRunning = false, hasFailed = false))
    val reading: StateFlow<Reading> = progress.asStateFlow()

    /** The last read. It goes on when nobody waits for it any more, and everything else in the store waits for it. */
    @Volatile
    private var last: Deferred<Boolean>? = null

    /** A sign-out under way, whichever screen has asked for it. [before] is what the state was when it began. */
    private class Ending(val before: SessionState, val follow: (suspend () -> Unit)?) {
        val result = CompletableDeferred<SignOut>()
    }

    private val ending = MutableStateFlow<Ending?>(null)

    /**
     * Who is signed in. [SessionMonitor] knows it all. The end of a session is also announced, and then the store has
     * the last word: the announcement can come late, when somebody else is in already.
     *
     * Nobody is signed out before what follows a sign-out is over. Until then there must be no screen to sign in on.
     *
     * The next visit comes with the session that begins it, or with what came after that, if that was over before
     * anybody looked. So it never shows an empty form on the way to a session.
     */
    val current: Flow<CurrentSession> =
        combine(
            merge(
                combine(monitor.state, monitor.visit) { _, _ -> latest() },
                events.invalidated.map {
                    // Before the store is asked: a visit that begins after its answer does not belong to it.
                    val now = latest()
                    if (store.read() == null) now.copy(first = SessionState.SignedOut) else latest()
                }
            ),
            ending
        ) { (now, visit), _ ->
            // As it is at this moment: what this is combined from can come in late, and in any order.
            val before = ending.value?.before
            val shown = before.takeIf { now == SessionState.SignedOut } ?: now
            CurrentSession(shown, isEnding = before != null, visit = visit)
        }.distinctUntilChanged()

    /**
     * Not what a flow has brought, for each comes in its own time. The visit first: then the state is that of the
     * visit, or a later one, and a visit that is newer still is on its way.
     */
    private fun latest(): Pair<SessionState, String> {
        val visit = monitor.visit.value
        return monitor.state.value to visit
    }

    /**
     * Reads the session, once at every start of the app, and again when the user asks. Never two at a time: after one
     * that took too long, asking again is waiting for the same one again. Whenever it ends, [current] knows.
     */
    fun read() {
        val before = progress.value
        if (before.isRunning || !progress.compareAndSet(before, before.copy(isRunning = true))) return
        scope.launch {
            val read = last?.takeIf { it.isActive } ?: scope.async { attempt("read") { store.read() } }
            last = read
            val hasWorked = withTimeoutOrNull(MAX_WAIT_MILLIS) { read.await() }
            if (hasWorked == null) Log.w("Session", "Not read: no answer")
            progress.value = Reading(isRunning = false, hasFailed = hasWorked != true)
        }
    }

    /** Waits for the read at the start of the app, however long it takes, and says whether it worked. */
    suspend fun awaitRead(): Boolean {
        reading.first { !it.isRunning }
        return last?.await() != false
    }

    /**
     * Ends the session, and then does what is to [follow] while nobody can sign in. The server and whoever has to know
     * are told before that. All of it goes on without the screen that asked for it, and each part has its limit.
     *
     * There is one at a time, and [current] shows it from the moment this returns. Whoever asks before that is over
     * gets the same end of the session. If they want the same to [follow], as `==` has it, they get how that went too.
     * Anything else is not going to happen, and counts as failed. The [source] is that of the first.
     */
    fun signOut(follow: (suspend () -> Unit)? = null, source: SignOutUseCase.Source? = null): Deferred<SignOut> {
        val mine = Ending(monitor.state.value, follow)
        val other = ending.getAndUpdate { it ?: mine }
        var result = SignOut.FAILED
        val work = scope.launch { result = if (other == null) end(source, follow) else other.resultFor(follow) }
        // Not in a finally, which is never reached when the scope is cancelled before the work first runs.
        work.invokeOnCompletion {
            if (other == null) ending.value = null
            mine.result.complete(result)
        }
        return mine.result
    }

    private suspend fun Ending.resultFor(wanted: (suspend () -> Unit)?): SignOut {
        val first = result.await()
        return when {
            first == SignOut.FAILED || wanted == follow -> first
            wanted != null -> SignOut.FOLLOW_UP_FAILED
            else -> SignOut.DONE
        }
    }

    private suspend fun end(source: SignOutUseCase.Source?, follow: (suspend () -> Unit)?): SignOut {
        beforeSignOut.track(source)
        knownTokens()?.let { beforeSignOut.run(it) }
        val result = clearAnd(follow)
        if (result != SignOut.FAILED) explain(source)
        return result
    }

    /** An older notice goes. The server can have refused the session while the steps ran, which is not why it ended. */
    private fun explain(source: SignOutUseCase.Source?) = when (source) {
        SignOutUseCase.Source.TOO_MANY_CODES -> notices.show(SessionNotice.TOO_MANY_CODE_ATTEMPTS)
        else -> notices.dismiss()
    }

    /**
     * Null if nobody is signed in, or if nobody knows. Then the store is not asked: it would go to the Keystore again,
     * and one that hangs would hold up the end of the session too, which can do without it.
     */
    private suspend fun knownTokens(): SessionTokens? {
        if (monitor.state.value !is SessionState.SignedIn) return null
        var tokens: SessionTokens? = null
        isDoneInTime("read before the end") { tokens = store.read() }
        return tokens
    }

    private suspend fun clearAnd(follow: (suspend () -> Unit)?): SignOut = when {
        !isDoneInTime("ended") { store.clear() } -> SignOut.FAILED
        follow != null && !isDoneInTime("followed up", follow) -> SignOut.FOLLOW_UP_FAILED
        else -> SignOut.DONE
    }

    /** After the limit it is called off. What the disk is busy with by then can still happen later. */
    private suspend fun isDoneInTime(what: String, block: suspend () -> Unit): Boolean {
        val work = scope.async { attempt(what, block) }
        val hasWorked = withTimeoutOrNull(MAX_WAIT_MILLIS) { work.await() }
        if (hasWorked == null) {
            Log.w("Session", "Not $what: no answer")
            work.cancel()
        }
        return hasWorked == true
    }
}
