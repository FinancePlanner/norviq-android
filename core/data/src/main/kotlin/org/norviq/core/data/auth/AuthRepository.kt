package org.norviq.core.data.auth

import java.time.LocalDate
import java.util.UUID
import org.norviq.core.model.auth.AuthForgotPasswordResponse
import org.norviq.core.model.auth.AuthLoginOutcome
import org.norviq.core.model.auth.AuthMfaChallengeResponse
import org.norviq.core.model.auth.AuthResponse
import org.norviq.core.model.auth.OAuthExchangeRequest
import org.norviq.core.model.auth.OAuthProvider
import org.norviq.core.model.auth.OAuthStartResponse

/**
 * What the server does for somebody who is not signed in. It keeps nothing: a session starts when its tokens are
 * stored, which is not done here.
 *
 * Every call that fails throws an [org.norviq.core.model.ApiException], also one whose answer cannot be read, such as
 * a sign-in without a session in it.
 */
interface AuthRepository {
    /** A session, or the request for a code that [verifyMfa] takes. */
    suspend fun login(email: String, password: String): AuthAnswer<AuthLoginOutcome>

    /** Creates the account and signs nobody in. */
    suspend fun register(
        username: String,
        email: String,
        password: String,
        confirmPassword: String,
        dateOfBirth: LocalDate
    )

    /** Has a code sent for [resetPassword]. The answer is the same if there is no such account. */
    suspend fun forgotPassword(email: String): AuthForgotPasswordResponse

    suspend fun resendResetCode(email: String): AuthForgotPasswordResponse

    suspend fun resetPassword(email: String, code: String, newPassword: String)

    suspend fun verifyMfa(challengeId: UUID, code: String): AuthAnswer<AuthResponse>

    suspend fun resendMfa(challengeId: UUID): AuthMfaChallengeResponse

    /** Where to sign in with [provider]. [appClient] is the build that the server sends the user back to. */
    suspend fun oauthStart(provider: OAuthProvider, redirectUri: String, appClient: String): OAuthStartResponse

    suspend fun oauthExchange(provider: OAuthProvider, request: OAuthExchangeRequest): AuthAnswer<AuthLoginOutcome>
}
