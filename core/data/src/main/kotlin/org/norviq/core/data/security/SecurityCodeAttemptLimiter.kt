package org.norviq.core.data.security

/**
 * Counts the wrong security codes on the lock screen, also over the end of the process. iOS has no such limit yet.
 *
 * To be used in this order: ask whether a code is right, call [recordFailure] whatever the answer is, and only then act
 * on it. `AppLockManager.clear()`, which opens the app for a right code, takes the count back. If the count is saved
 * only after a wrong code, a storage that cannot be written gives endless guesses: a wrong code ends in an error, and
 * the right one still opens the app.
 */
interface SecurityCodeAttemptLimiter {
    /**
     * Counts one more, and returns how many are left once that is saved. A wrong code after which 0 are left has to
     * sign the user out.
     *
     * @throws java.io.IOException if the count cannot be read or saved this time. It is not known then, and what the
     * code was must not be told or used.
     */
    suspend fun recordFailure(): Int

    /**
     * Starts again: after a right code, the phone's own unlock, and at the end of a session. Whatever is counted after
     * this was called is not lost with it.
     *
     * @throws java.io.IOException if that cannot be saved this time. The next [recordFailure] makes up for it.
     */
    suspend fun reset()

    companion object {
        const val MAX_ATTEMPTS = 10
    }
}
