package org.norviq.app.security

import org.norviq.core.data.security.DeviceAuthResult
import org.norviq.core.data.security.DeviceAuthenticator

/**
 * Stands in for the phone's own unlock until the app can ask for it. No screen uses the lock yet.
 *
 * It says that the phone can be asked, and then fails. So if it were left in, the app would stay locked, which somebody
 * notices. With the opposite answer the lock would quietly be left out.
 */
internal object PromptToCome : DeviceAuthenticator {
    override fun availability() = DeviceAuthenticator.Availability.AVAILABLE

    override suspend fun authenticate(title: String) = DeviceAuthResult.UNAVAILABLE
}
