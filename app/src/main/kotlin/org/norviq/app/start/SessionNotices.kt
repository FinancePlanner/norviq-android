package org.norviq.app.start

import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.merge
import org.norviq.app.SessionNotice
import org.norviq.core.datastore.SessionMonitor
import org.norviq.core.datastore.SessionState
import org.norviq.core.network.SessionEvents

/** Why the user has to sign in again, until they have read it. Nothing, if signing out was their own choice. */
@Singleton
internal class SessionNotices @Inject constructor(
    private val events: SessionEvents,
    private val monitor: SessionMonitor
) {
    private val current = MutableStateFlow<SessionNotice?>(null)
    val notice: StateFlow<SessionNotice?> = current.asStateFlow()

    /** Until the process ends. Whoever signs in no longer needs to know why they had to. */
    suspend fun follow() = merge(
        events.invalidated.map { SessionNotice.SESSION_EXPIRED },
        monitor.state.filter { it is SessionState.SignedIn }.map { null }
    ).collect { current.value = it }

    fun show(notice: SessionNotice) {
        current.value = notice
    }

    fun dismiss() {
        current.value = null
    }
}
