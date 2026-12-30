package org.norviq.core.data.auth

import java.io.IOException
import javax.inject.Inject
import org.norviq.core.model.auth.AuthLogoutRequest
import org.norviq.core.network.EnvironmentProvider
import org.norviq.core.network.SessionTokens

/**
 * Tells the server that the sign-in is over. It then refuses every refresh token of it, also one that a refresh has
 * just stored. So once is enough, unlike on iOS, which asks a second time and an older route as well.
 *
 * Best effort: without it the tokens are gone from the phone all the same, and end by themselves.
 */
internal class RevokeSignIn @Inject constructor(
    private val api: AuthApi,
    private val environments: EnvironmentProvider
) : SessionEndStep {
    override suspend fun beforeEnd(tokens: SessionTokens) {
        // The call goes to the environment of the settings. The token may go to no other than its own.
        if (tokens.environment != environments.current()) return
        try {
            api.logout(AuthLogoutRequest(tokens.refreshToken))
        } catch (_: IOException) {
            // Offline, or the server does not know the token. An ApiException is one of these too.
        }
    }
}
