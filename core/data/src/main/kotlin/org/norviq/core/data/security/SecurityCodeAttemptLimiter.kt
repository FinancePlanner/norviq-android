package org.norviq.core.data.security

/**
 * Counts the wrong security codes on the lock screen, also over the end of the process. iOS has no such limit yet.
 *
 * To be used in this order: ask whether a code is right, call [recordFailure] whatever the answer is, and only then act
 * on both:
 *
 * 1. Fewer than 0 left: sign the user out, even if the code was right. The attempts were used up before this one, and
 *    somebody has ended the app before that could sign the user out.
 * 2. The code was right: `AppLockManager.clear()`, which opens the app and takes the count back.
 * 3. 0 left: sign the user out.
 * 4. Otherwise the code was wrong, and there are more attempts.
 *
 * If only wrong codes were counted, a storage that cannot be written would give endless guesses: a wrong code would end
 * in an error, and the right one still open the app.
 */
interface SecurityCodeAttemptLimiter {
    /**
     * Counts one more, and returns how many are left once that is saved. Negative if there were none left for this one.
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
