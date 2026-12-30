package org.norviq.core.data.auth

import org.norviq.core.model.auth.OAuthExchangeRequest
import org.norviq.core.model.auth.OAuthLinkResponse
import org.norviq.core.model.auth.OAuthLinkedAccountsResponse
import org.norviq.core.model.auth.OAuthStartRequest
import org.norviq.core.model.auth.OAuthStartResponse
import org.norviq.core.network.UnauthorizedIsAnswer
import retrofit2.http.Body
import retrofit2.http.GET
import retrofit2.http.POST
import retrofit2.http.Path

/**
 * The calls about the providers of the account that is signed in (`internal/features/identity` in the backend). For the
 * two that connect one, a 401 that is still there after a refresh is about the flow, and does not end the session.
 */
internal interface AccountLinkingApi {
    /** Which providers are connected. */
    @GET("v1/auth/oauth/identities")
    suspend fun identities(): OAuthLinkedAccountsResponse

    /** [provider] is `OAuthProvider.wire`. */
    @UnauthorizedIsAnswer
    @POST("v1/auth/oauth/{provider}/link/start")
    suspend fun linkStart(@Path("provider") provider: String, @Body request: OAuthStartRequest): OAuthStartResponse

    /** [provider] is `OAuthProvider.wire`. */
    @UnauthorizedIsAnswer
    @POST("v1/auth/oauth/{provider}/link/exchange")
    suspend fun linkExchange(@Path("provider") provider: String, @Body request: OAuthExchangeRequest): OAuthLinkResponse
}
