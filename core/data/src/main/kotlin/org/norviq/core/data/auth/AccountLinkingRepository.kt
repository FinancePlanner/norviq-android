package org.norviq.core.data.auth

import org.norviq.core.model.auth.OAuthLinkResponse
import org.norviq.core.model.auth.OAuthLinkedAccount
import org.norviq.core.model.auth.OAuthProvider

/**
 * The providers of the account that is signed in. `AccountLinkingHTTPClient` on iOS.
 *
 * A call that the server refuses, or that does not get through, throws an [org.norviq.core.model.ApiException].
 * [connect] can also throw an [org.norviq.core.data.auth.oauth.OAuthException], for what happens in the browser.
 */
interface AccountLinkingRepository {
    /** The providers, connected or not. */
    suspend fun linkedAccounts(): List<OAuthLinkedAccount>

    /** Connects [provider] to the account, through the browser. A refusal does not end the session. */
    suspend fun connect(provider: OAuthProvider): OAuthLinkResponse
}
