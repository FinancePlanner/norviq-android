package org.norviq.app.start

import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import org.norviq.core.analytics.Analytics
import org.norviq.core.common.DispatcherProvider
import org.norviq.core.datastore.SessionMonitor
import org.norviq.core.datastore.SessionState
import org.norviq.core.network.TokenStore
import org.norviq.core.network.userId

/**
 * Tells analytics and crash reports who uses the app, and to forget them when a session ends, whoever ended it and
 * whether or not a screen is open.
 *
 * The services remember their user across launches. So an end nobody told them about, because the process was gone or
 * because it failed, is told at the next launch, and [note] is how that one knows.
 */
@Singleton
internal class SessionIdentity @Inject constructor(
    private val analytics: Analytics,
    private val monitor: SessionMonitor,
    private val store: TokenStore,
    private val note: IdentityNote,
    private val dispatchers: DispatcherProvider
) {
    private val isSettled = MutableStateFlow(false)

    /** Follows the session until the process ends. */
    suspend fun follow(): Nothing = withContext(dispatchers.io) {
        monitor.state.collect {
            when (it) {
                SessionState.Unknown -> Unit
                SessionState.SignedOut -> forget()
                is SessionState.SignedIn -> tellAbout(it.sessionId)
            }
            if (it != SessionState.Unknown) isSettled.value = true
        }
    }

    /** Waits until the services have been told about the session the app started with. */
    suspend fun awaitSettled() {
        isSettled.first { it }
    }

    private fun forget() {
        val sessionId = note.read() ?: return
        analytics.reset { note.remove(sessionId) }
    }

    private suspend fun tellAbout(sessionId: String) {
        val told = note.read()
        if (told != sessionId) {
            // One session can follow another so fast that nobody saw the end of the first.
            if (told != null) analytics.reset()
            // Without the note nobody could be sure that this user is forgotten later.
            if (!note.write(sessionId)) return
        }
        store.read()?.takeIf { it.sessionId == sessionId }?.userId?.let { analytics.identify(it.toString()) }
    }
}
