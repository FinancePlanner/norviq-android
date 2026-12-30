package org.norviq.core.data.auth

import org.norviq.core.model.auth.OAuthExchangeRequest
import org.norviq.core.model.auth.OAuthLinkResponse
import org.norviq.core.model.auth.OAuthStartRequest
import org.norviq.core.model.auth.OAuthStartResponse
import org.norviq.core.network.UnauthorizedIsAnswer
import retrofit2.http.Body
import retrofit2.http.POST
import retrofit2.http.Path

/**
 * The calls that connect a provider to the account that is signed in (`internal/features/identity` in the backend). A
 * 401 that is still there after a refresh is about the flow, and does not end the session.
 */
internal interface AccountLinkingApi {
    /** [provider] is `OAuthProvider.wire`. */
    @UnauthorizedIsAnswer
    @POST("v1/auth/oauth/{provider}/link/start")
    suspend fun linkStart(@Path("provider") provider: String, @Body request: OAuthStartRequest): OAuthStartResponse

    /** [provider] is `OAuthProvider.wire`. */
    @UnauthorizedIsAnswer
    @POST("v1/auth/oauth/{provider}/link/exchange")
    suspend fun linkExchange(@Path("provider") provider: String, @Body request: OAuthExchangeRequest): OAuthLinkResponse
}
