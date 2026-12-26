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

/** The saved session, as the app starts with it and as the screens follow it. */
@Singleton
internal class SessionAccess @Inject constructor(
    private val store: TokenStore,
    monitor: SessionMonitor,
    events: SessionEvents,
    @param:AppScope private val scope: CoroutineScope
) {
    private val progress = MutableStateFlow(Reading(isRunning = false, hasFailed = false))
    val reading: StateFlow<Reading> = progress.asStateFlow()

    /** The last read. It goes on when nobody waits for it any more, and everything else in the store waits for it. */
    @Volatile
    private var last: Deferred<Boolean>? = null

    /**
     * Who is signed in. [SessionMonitor] knows it all. The end of a session is also announced, and then the store has
     * the last word: the announcement can come late, when somebody else is in already.
     */
    val state: Flow<SessionState> =
        merge(
            monitor.state,
            events.invalidated.map { if (store.read() == null) SessionState.SignedOut else monitor.state.value }
        )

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
     * False if the session is still there. Otherwise it has ended, and [afterwards] has been called. Both go on without
     * the screen that asked for them, and so does the limit.
     */
    suspend fun signOut(afterwards: suspend () -> Unit = {}): Boolean = scope.async {
        val ending = scope.async { attempt("ended") { store.clear() } }
        val hasWorked = withTimeoutOrNull(MAX_WAIT_MILLIS) { ending.await() }
        // Whoever hears that it failed must not be signed out later, when the store is free again.
        if (hasWorked == null) ending.cancel()
        if (hasWorked == true) attempt("followed up", afterwards)
        hasWorked == true
    }.await()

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
