package org.norviq.core.data.auth.oauth

import java.net.URI
import java.net.URISyntaxException
import java.util.UUID
import javax.inject.Inject
import javax.inject.Named
import org.norviq.core.data.auth.AccountLinkingApi
import org.norviq.core.data.auth.AuthAnswer
import org.norviq.core.data.auth.AuthRepository
import org.norviq.core.data.auth.oauth.OAuthException.Kind
import org.norviq.core.datastore.PendingOAuthFlow
import org.norviq.core.datastore.PendingOAuthFlow.Purpose
import org.norviq.core.model.auth.AuthLoginOutcome
import org.norviq.core.model.auth.OAuthExchangeRequest
import org.norviq.core.model.auth.OAuthLinkResponse
import org.norviq.core.model.auth.OAuthProvider
import org.norviq.core.model.auth.OAuthStartRequest
import org.norviq.core.network.EnvironmentProvider

/** What the provider gives for a session. Not a data class, whose `toString` would print it. */
internal class OAuthGrant(val code: String, val state: String)

/**
 * The two calls of a flow. Both go to the environment that its redirect address is in: a debug build can change the
 * environment in between, and the flow is over then.
 */
internal class OAuthServer @Inject constructor(
    private val auth: AuthRepository,
    private val linking: AccountLinkingApi,
    private val environments: EnvironmentProvider,
    @param:Named("oauthAppClient") private val appClient: String
) {
    /** Not a data class: the address has the state in it. */
    class Start(val flowId: UUID, val authorizationUrl: String, val redirectUri: String)

    suspend fun start(provider: OAuthProvider, purpose: Purpose): Start {
        val redirectUri = currentRedirectUri(provider)
        val answer = when (purpose) {
            Purpose.LOGIN -> auth.oauthStart(provider, redirectUri, appClient)
            Purpose.LINK -> linking.linkStart(provider.wire, OAuthStartRequest(redirectUri, appClient))
        }
        if (redirectUri != currentRedirectUri(provider)) throw OAuthException(Kind.UNABLE_TO_START)
        if (!isSecure(answer.authorizationURL)) throw OAuthException(Kind.INVALID_AUTHORIZATION_URL)
        return Start(answer.flowId, answer.authorizationURL, redirectUri)
    }

    suspend fun signIn(flow: PendingOAuthFlow, grant: OAuthGrant): AuthAnswer<AuthLoginOutcome> =
        auth.oauthExchange(flow.provider, request(flow, grant))

    suspend fun link(flow: PendingOAuthFlow, grant: OAuthGrant): OAuthLinkResponse =
        linking.linkExchange(flow.provider.wire, request(flow, grant))

    private fun request(flow: PendingOAuthFlow, grant: OAuthGrant): OAuthExchangeRequest {
        val flowId = flow.flowId.toUuid()
        if (flowId == null || flow.redirectUri != currentRedirectUri(flow.provider)) {
            throw OAuthException(Kind.CANCELLED)
        }
        return OAuthExchangeRequest(flowId, grant.code, grant.state, flow.redirectUri)
    }

    private fun currentRedirectUri(provider: OAuthProvider) = redirectUri(environments.current().apiBaseUrl, provider)
}

/** The page of the backend that sends the browser back to the app. */
internal fun redirectUri(apiBaseUrl: String, provider: OAuthProvider): String =
    "${apiBaseUrl.trimEnd('/')}/v1/auth/oauth/${provider.wire}/callback"

/** Also in the local environment: the providers have no other address. */
private fun isSecure(address: String): Boolean = try {
    URI(address).run { scheme.equals("https", ignoreCase = true) && !host.isNullOrEmpty() }
} catch (_: URISyntaxException) {
    // Dropped on purpose: its message quotes the address.
    false
}

private fun String.toUuid(): UUID? = try {
    UUID.fromString(this)
} catch (_: IllegalArgumentException) {
    // Dropped on purpose: its message quotes the ID.
    null
}
