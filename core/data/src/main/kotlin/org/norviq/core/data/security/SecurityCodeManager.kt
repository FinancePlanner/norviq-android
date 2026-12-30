package org.norviq.core.data.security

/**
 * The six digits that open the app's lock, if the user has set any. `SecurityCodeManager` in `AppLockManager.swift` on
 * iOS.
 *
 * The code is of one session and goes with it. The phone keeps no more than a salted hash of it, and the server never
 * hears of it.
 *
 * All calls take turns. Each of them can throw an [java.io.IOException] if the phone's storage does not answer this
 * time, except [isEnabled] and [forget]. Nothing has changed then, and the same call can be made again.
 *
 * A [setCode], [changeCode] or [removeCode] that is cancelled can still take effect, for the storage finishes a write
 * that has begun. So whoever shows whether there is a code asks for it again.
 */
interface SecurityCodeManager {
    /** Also true if the storage cannot say it this time. There may be a code, so the lock has to stay up. */
    suspend fun isEnabled(): Boolean

    /**
     * Sets [code], in place of any there was.
     *
     * @throws SecurityCodeException `INVALID_CODE` unless it is six digits, 0 to 9.
     */
    suspend fun setCode(code: String)

    /** @throws SecurityCodeException `INVALID_CODE`, or `NOT_CONFIGURED` if there is no code. */
    suspend fun verify(code: String): Boolean

    /** @throws SecurityCodeException as [verify] and [setCode], and `VERIFICATION_FAILED` if [current] is wrong. */
    suspend fun changeCode(current: String, new: String)

    /** @throws SecurityCodeException as [verify], and `VERIFICATION_FAILED` if [current] is wrong. */
    suspend fun removeCode(current: String)

    /** Removes the code without asking for it, at the end of a session. A failure is logged and not thrown. */
    suspend fun forget()
}
