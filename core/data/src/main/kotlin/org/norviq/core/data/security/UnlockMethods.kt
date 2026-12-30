package org.norviq.core.data.security

import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import org.norviq.core.data.security.DeviceAuthenticator.Availability

/** What can open the lock: the phone's own unlock and the security code. */
internal class UnlockMethods(
    private val device: DeviceAuthenticator,
    private val securityCode: SecurityCodeManager,
    /** Told the class of an error, never its message. */
    private val log: (String) -> Unit
) {
    /** Whether the phone can ask for its own unlock. Also true if that cannot be said. */
    @Suppress("TooGenericExceptionCaught")
    fun canAsk(): Boolean = try {
        device.availability() == Availability.AVAILABLE
    } catch (e: Exception) {
        log("Phone's unlock not known: ${e.javaClass.name}")
        true
    }

    /** Whether nothing could open the lock. The code is only looked for if the phone cannot be asked. */
    suspend fun areNone(): Boolean = !canAsk() && !securityCode.isEnabled()

    /** Never [DeviceAuthResult.AUTHENTICATED] if the caller was cancelled while the user was asked. */
    @Suppress("TooGenericExceptionCaught")
    suspend fun ask(title: String): DeviceAuthResult = try {
        device.authenticate(title).also { currentCoroutineContext().ensureActive() }
    } catch (e: Exception) {
        // A cancellation is a failure like any other, unless it is this call that is cancelled.
        currentCoroutineContext().ensureActive()
        log("Phone's unlock not asked for: ${e.javaClass.name}")
        DeviceAuthResult.UNAVAILABLE
    }
}
