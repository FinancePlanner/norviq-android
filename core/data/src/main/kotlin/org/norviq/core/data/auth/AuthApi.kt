package org.norviq.core.data.auth

import org.norviq.core.model.auth.AuthForgotPasswordRequest
import org.norviq.core.model.auth.AuthForgotPasswordResponse
import org.norviq.core.model.auth.AuthLoginOutcome
import org.norviq.core.model.auth.AuthLoginRequest
import org.norviq.core.model.auth.AuthLogoutRequest
import org.norviq.core.model.auth.AuthMfaChallengeResponse
import org.norviq.core.model.auth.AuthMfaResendRequest
import org.norviq.core.model.auth.AuthMfaVerifyRequest
import org.norviq.core.model.auth.AuthRegisterRequest
import org.norviq.core.model.auth.AuthResetPasswordRequest
import org.norviq.core.model.auth.AuthResponse
import org.norviq.core.model.auth.OAuthExchangeRequest
import org.norviq.core.model.auth.OAuthStartRequest
import org.norviq.core.model.auth.OAuthStartResponse
import org.norviq.core.network.MfaCapable
import org.norviq.core.network.NoAuth
import retrofit2.Response
import retrofit2.http.Body
import retrofit2.http.POST
import retrofit2.http.Path

/**
 * The calls that need no session (`internal/features/identity` in the backend). None sends a token, and a 401 is the
 * answer to the call and says nothing about a session.
 *
 * The three that can start a session give the whole [Response], which knows the environment the call was sent to. A
 * call that failed throws there as everywhere else, so such a response is always a good one.
 */
internal interface AuthApi {
    /** The server answers with a session, which nobody reads: the user signs in next. */
    @NoAuth
    @POST("v1/auth/register")
    suspend fun register(@Body request: AuthRegisterRequest)

    @NoAuth
    @MfaCapable
    @POST("v1/auth/login")
    suspend fun login(@Body request: AuthLoginRequest): Response<AuthLoginOutcome>

    @NoAuth
    @POST("v1/auth/forgot-password")
    suspend fun forgotPassword(@Body request: AuthForgotPasswordRequest): AuthForgotPasswordResponse

    @NoAuth
    @POST("v1/auth/resend-reset")
    suspend fun resendResetCode(@Body request: AuthForgotPasswordRequest): AuthForgotPasswordResponse

    @NoAuth
    @POST("v1/auth/reset-password")
    suspend fun resetPassword(@Body request: AuthResetPasswordRequest)

    @NoAuth
    @MfaCapable
    @POST("v1/auth/mfa/verify")
    suspend fun verifyMfa(@Body request: AuthMfaVerifyRequest): Response<AuthResponse>

    @NoAuth
    @MfaCapable
    @POST("v1/auth/mfa/resend")
    suspend fun resendMfa(@Body request: AuthMfaResendRequest): AuthMfaChallengeResponse

    /** [provider] is `OAuthProvider.wire`. */
    @NoAuth
    @POST("v1/auth/oauth/{provider}/start")
    suspend fun oauthStart(@Path("provider") provider: String, @Body request: OAuthStartRequest): OAuthStartResponse

    /** [provider] is `OAuthProvider.wire`. */
    @NoAuth
    @MfaCapable
    @POST("v1/auth/oauth/{provider}/exchange")
    suspend fun oauthExchange(
        @Path("provider") provider: String,
        @Body request: OAuthExchangeRequest
    ): Response<AuthLoginOutcome>

    /** Ends the sign-in that the refresh token belongs to. */
    @NoAuth
    @POST("v1/auth/logout")
    suspend fun logout(@Body request: AuthLogoutRequest)
}
