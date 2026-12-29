package org.norviq.core.datastore

import kotlinx.coroutines.flow.StateFlow

/** Tells the app whether somebody is signed in, whoever changed that. */
interface SessionMonitor {
    /**
     * [SessionState.Unknown] until the first `TokenStore.read()` succeeds, so the app reads once when it starts.
     * A new state is published once API calls can be made in it.
     */
    val state: StateFlow<SessionState>

    /**
     * The id of this visit to the signed-out screens: what is typed there belongs to it. Empty until the first read,
     * and known before [state] leaves [SessionState.Unknown].
     *
     * Every sign-in begins the next visit, so whoever comes to those screens after it finds nothing of the one before.
     * The new id and the new session are published in one step: whoever sees this one first and then looks at [state]
     * finds the session it came with, or what came after that. A refresh and a sign-out leave it as it is. It is no
     * secret, and the next process finds it again.
     */
    val visit: StateFlow<String>
}

/** Who is signed in, without the tokens. */
sealed interface SessionState {
    /** The saved session has not been read yet, or could not be this time. */
    data object Unknown : SessionState

    data object SignedOut : SessionState

    /** [sessionId] tells one sign-in from the next. */
    data class SignedIn(val sessionId: String) : SessionState
}
