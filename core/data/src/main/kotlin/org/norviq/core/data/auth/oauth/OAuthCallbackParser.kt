package org.norviq.core.data.auth.oauth

import android.net.Uri
import org.norviq.core.data.auth.oauth.OAuthException.Kind

private const val HOST = "oauth"
private const val PATH = "/callback"

/**
 * Reads the address that the browser came back to, which can be from any app. Only the server knows whether the state
 * is that of the flow.
 *
 * @throws OAuthException if there is no grant in it.
 */
internal fun grantFrom(callback: Uri, scheme: String): OAuthGrant {
    // First: the query of an address without "//" cannot be asked for.
    val isOurs = callback.scheme == scheme && callback.encodedAuthority == HOST && callback.encodedPath == PATH
    if (!isOurs) throw OAuthException(Kind.INVALID_CALLBACK)
    val code = callback.getQueryParameter("code").orEmpty()
    val state = callback.getQueryParameter("state").orEmpty()
    val problem = when {
        callback.getQueryParameter("error") != null -> Kind.DENIED
        code.isBlank() -> Kind.MISSING_CODE
        state.isBlank() -> Kind.MISSING_STATE
        else -> null
    }
    return if (problem == null) OAuthGrant(code, state) else throw OAuthException(problem)
}
