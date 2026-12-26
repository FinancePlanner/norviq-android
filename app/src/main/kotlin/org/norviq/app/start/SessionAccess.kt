package org.norviq.app.start

import android.util.Log
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.merge
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import org.norviq.app.di.AppScope
import org.norviq.core.datastore.SessionMonitor
import org.norviq.core.datastore.SessionState
import org.norviq.core.network.SessionEvents
import org.norviq.core.network.TokenStore

/** Nobody waits longer than this for the store. A Keystore that hangs may do so until the phone is restarted. */
private const val MAX_WAIT_MILLIS = 15_000L

/**
 * How far the app is with reading the saved session. [hasFailed] also stands for a read that took too long, and stays
 * until the next one. Once the session is known, however late, it no longer matters.
 */
internal data class Reading(val isRunning: Boolean, val hasFailed: Boolean)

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
    @param:AppScope private val scope: CoroutineScope
) {
    private val progress = MutableStateFlow(Reading(isRunning = false, hasFailed = false))
    val reading: StateFlow<Reading> = progress.asStateFlow()

    /** The last read. It goes on when nobody waits for it any more, and everything else in the store waits for it. */
    @Volatile
    private var last: Deferred<Boolean>? = null

    /** The sign-out that is under way, or the last one. */
    @Volatile
    private var signOut: Deferred<SignOut>? = null

    /** What the state was when that began, until it is over. */
    private val before = MutableStateFlow<SessionState?>(null)

    /**
     * Who is signed in. [SessionMonitor] knows it all. The end of a session is also announced, and then the store has
     * the last word: the announcement can come late, when somebody else is in already.
     *
     * Nobody is signed out before what follows a sign-out is over. Until then there must be no screen to sign in on.
     */
    val state: Flow<SessionState> =
        combine(
            merge(
                monitor.state,
                events.invalidated.map { if (store.read() == null) SessionState.SignedOut else monitor.state.value }
            ),
            before
        ) { now, _ -> before.value.takeIf { now == SessionState.SignedOut } ?: now }

    /**
     * Reads the session, once at every start of the app, and again when the user asks. Never two at a time: after one
     * that took too long, asking again is waiting for the same one again. Whenever it ends, [state] knows.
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
     * Ends the session, and then does what is to [follow] while nobody can sign in. All of it goes on without the
     * screen that asked for it, and each part has its limit. Whoever asks while it is under way waits for the same one.
     */
    suspend fun signOut(follow: suspend () -> Unit = {}): SignOut {
        val current =
            signOut?.takeIf { it.isActive } ?: scope.async { endAnd(follow) }.also { signOut = it }
        return current.await()
    }

    private suspend fun endAnd(follow: suspend () -> Unit): SignOut {
        before.value = monitor.state.value
        return try {
            when {
                !isDoneInTime("ended") { store.clear() } -> SignOut.FAILED
                !isDoneInTime("followed up", follow) -> SignOut.FOLLOW_UP_FAILED
                else -> SignOut.DONE
            }
        } finally {
            before.value = null
        }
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

    /** What fails here is the Keystore or the disk, in any way they like. Only the class goes to the log. */
    @Suppress("TooGenericExceptionCaught")
    private suspend fun attempt(what: String, block: suspend () -> Unit): Boolean = try {
        block()
        true
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        Log.w("Session", "Not $what: ${e.javaClass.name}")
        false
    }
}
