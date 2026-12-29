package org.norviq.core.data.auth

import java.time.LocalDate
import java.util.UUID
import javax.inject.Inject
import org.norviq.core.model.auth.AuthForgotPasswordRequest
import org.norviq.core.model.auth.AuthForgotPasswordResponse
import org.norviq.core.model.auth.AuthLoginOutcome
import org.norviq.core.model.auth.AuthLoginRequest
import org.norviq.core.model.auth.AuthMfaChallengeResponse
import org.norviq.core.model.auth.AuthMfaResendRequest
import org.norviq.core.model.auth.AuthMfaVerifyRequest
import org.norviq.core.model.auth.AuthRegisterRequest
import org.norviq.core.model.auth.AuthResetPasswordRequest
import org.norviq.core.model.auth.AuthResponse
import org.norviq.core.model.auth.OAuthExchangeRequest
import org.norviq.core.model.auth.OAuthProvider
import org.norviq.core.model.auth.OAuthStartRequest
import org.norviq.core.model.auth.OAuthStartResponse
import org.norviq.core.network.environment
import retrofit2.Response

internal class AuthRepositoryImpl @Inject constructor(private val api: AuthApi) : AuthRepository {
    override suspend fun login(email: String, password: String): AuthAnswer<AuthLoginOutcome> =
        api.login(AuthLoginRequest(email, password)).toAnswer()

    override suspend fun register(
        username: String,
        email: String,
        password: String,
        confirmPassword: String,
        dateOfBirth: LocalDate
    ) = api.register(
        AuthRegisterRequest(
            username = username,
            email = email,
            password = password,
            confirmPassword = confirmPassword,
            // The day itself. Midnight where the user is can be the day before in UTC, which is what iOS sends.
            dateOfBirth = "${dateOfBirth}T00:00:00Z"
        )
    )

    override suspend fun forgotPassword(email: String): AuthForgotPasswordResponse =
        api.forgotPassword(AuthForgotPasswordRequest(email))

    override suspend fun resendResetCode(email: String): AuthForgotPasswordResponse =
        api.resendResetCode(AuthForgotPasswordRequest(email))

    override suspend fun resetPassword(email: String, code: String, newPassword: String) =
        api.resetPassword(AuthResetPasswordRequest(email, code, newPassword))

    override suspend fun verifyMfa(challengeId: UUID, code: String): AuthAnswer<AuthResponse> =
        api.verifyMfa(AuthMfaVerifyRequest(challengeId, code)).toAnswer()

    override suspend fun resendMfa(challengeId: UUID): AuthMfaChallengeResponse =
        api.resendMfa(AuthMfaResendRequest(challengeId))

    override suspend fun oauthStart(
        provider: OAuthProvider,
        redirectUri: String,
        appClient: String
    ): OAuthStartResponse = api.oauthStart(provider.wire, OAuthStartRequest(redirectUri, appClient))

    override suspend fun oauthExchange(
        provider: OAuthProvider,
        request: OAuthExchangeRequest
    ): AuthAnswer<AuthLoginOutcome> = api.oauthExchange(provider.wire, request).toAnswer()

    /**
     * The HTTP client has already thrown if the call failed, and the converter if the answer cannot be read. So there
     * is always a body here.
     */
    private fun <T : Any> Response<T>.toAnswer() = AuthAnswer(
        value = body() ?: error("a good answer without its body"),
        environment = raw().environment() ?: error("a call without its environment")
    )
}
