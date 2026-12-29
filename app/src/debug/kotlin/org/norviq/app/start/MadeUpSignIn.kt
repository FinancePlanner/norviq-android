package org.norviq.app.start

import java.util.Base64
import java.util.UUID
import javax.inject.Inject
import org.norviq.app.R
import org.norviq.core.datastore.SettingsRepository
import org.norviq.core.network.SessionTokens
import org.norviq.core.network.TokenStore

/**
 * Signs in a user who does not exist, until there is a screen to sign in on. The session is new every time and goes
 * through the real store. Nothing has signed the tokens, so no server takes them.
 */
internal class MadeUpSignIn @Inject constructor(
    private val store: TokenStore,
    private val settings: SettingsRepository
) : DebugSignIn {
    override val title = R.string.app_enter_shell

    override suspend fun signIn() = store.write(
        SessionTokens(
            accessToken = accessTokenOf(UUID.randomUUID()),
            refreshToken = "made-up-refresh-token",
            accessExpiresAt = null,
            sessionId = UUID.randomUUID().toString(),
            environment = settings.settings.value.environment
        )
    )

    private fun accessTokenOf(userId: UUID) =
        listOf("""{"alg":"none"}""", """{"userId":"$userId","madeUp":true}""", "not signed")
            .joinToString(".") { Base64.getUrlEncoder().withoutPadding().encodeToString(it.encodeToByteArray()) }
}
