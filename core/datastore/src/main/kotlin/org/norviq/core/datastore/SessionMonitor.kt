package org.norviq.core.datastore

import kotlinx.coroutines.flow.StateFlow

/** Tells the app whether somebody is signed in, whoever changed that. */
interface SessionMonitor {
    /**
     * [SessionState.Unknown] until the first `TokenStore.read()` succeeds, so the app reads once when it starts.
     * A new state is published once API calls can be made in it.
     */
    val state: StateFlow<SessionState>
}

/** Who is signed in, without the tokens. */
sealed interface SessionState {
    /** The saved session has not been read yet, or could not be this time. */
    data object Unknown : SessionState

    data object SignedOut : SessionState

    /** [sessionId] tells one sign-in from the next. */
    data class SignedIn(val sessionId: String) : SessionState
}
