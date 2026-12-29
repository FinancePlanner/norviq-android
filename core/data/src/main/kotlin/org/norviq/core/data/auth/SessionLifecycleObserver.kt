package org.norviq.core.data.auth

/** Told when a session starts and ends. Bound `@IntoSet`; the app calls every one. */
interface SessionLifecycleObserver {
    /** [userId] is the UUID in upper case, or empty if the token has none. */
    suspend fun onSignedIn(userId: String) {}

    suspend fun onForeground() {}

    /** Before a sign-out that the user chose, with the tokens still there. A session that the server ends skips it. */
    suspend fun onWillInvalidate() {}

    /** After every end of a session. */
    fun onDidInvalidate() {}
}
