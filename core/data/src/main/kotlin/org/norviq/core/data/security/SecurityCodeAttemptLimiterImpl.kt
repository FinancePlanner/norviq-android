package org.norviq.core.data.security

import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.norviq.core.data.security.SecurityCodeAttemptLimiter.Companion.MAX_ATTEMPTS
import org.norviq.core.datastore.AppLockPreferences

/** The attempts were used up before this one. */
private const val NONE_BEFORE = -1

internal class SecurityCodeAttemptLimiterImpl(private val preferences: AppLockPreferences) :
    SecurityCodeAttemptLimiter {
    /**
     * Whoever asks first is served first. So the end of a session, which only has to ask, resets the count before
     * anybody in the next one adds to it.
     */
    private val turn = Mutex()

    /** A reset has begun and has not been saved. The count is still that of before, and maybe of somebody else. */
    private var owesReset = false

    override suspend fun recordFailure(): Int = turn.withLock {
        if (owesReset) resetNow()
        val count = preferences.addFailedCodeAttempt()
        // Whoever goes on long enough gets a count below 0, for it is an Int. That is no new guess either.
        if (count in 1..MAX_ATTEMPTS) MAX_ATTEMPTS - count else NONE_BEFORE
    }

    override suspend fun reset() = turn.withLock { resetNow() }

    private suspend fun resetNow() {
        owesReset = true
        preferences.resetFailedCodeAttempts()
        owesReset = false
    }
}
