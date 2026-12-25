package org.norviq.app.start

import android.util.Log
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.merge
import kotlinx.coroutines.launch
import org.norviq.app.di.AppScope
import org.norviq.core.datastore.SessionMonitor
import org.norviq.core.datastore.SessionState
import org.norviq.core.network.SessionEvents
import org.norviq.core.network.TokenStore

/** How far the app is with reading the saved session. [hasFailed] stays until a read works. */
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

    /**
     * Who is signed in. [SessionMonitor] knows it all. The end of a session is also announced, and then the store has
     * the last word: the announcement can come late, when somebody else is in already.
     */
    val state: Flow<SessionState> =
        merge(
            monitor.state,
            events.invalidated.map { if (store.read() == null) SessionState.SignedOut else monitor.state.value }
        )

    /** Reads the session, once at every start of the app, and again when the user asks. Never two at a time. */
    fun read() {
        val before = progress.value
        if (before.isRunning || !progress.compareAndSet(before, before.copy(isRunning = true))) return
        scope.launch { progress.value = Reading(isRunning = false, hasFailed = !attempt("read") { store.read() }) }
    }

    /** Waits for the read at the start of the app, and says whether it worked. */
    suspend fun awaitRead(): Boolean = !reading.first { !it.isRunning }.hasFailed

    /** False if the session is still there. Not undone when the screen that asked for it is gone. */
    suspend fun signOut(): Boolean = scope.async { attempt("ended") { store.clear() } }.await()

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
