// JsonNames: the names an older server used, which AuthHTTPClient.swift still reads.
@file:OptIn(ExperimentalSerializationApi::class)

package org.norviq.core.model.auth

import java.time.Instant
import java.util.UUID
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonNames
import org.norviq.core.model.serializers.UppercaseUuidSerializer

// Every class with a secret or something personal (a password, a code, a token, an e-mail, a name, the date of birth)
// has its own toString, which leaves it out: a generated one can end up in a log or a crash report. Retrofit keeps the
// arguments of a call on its request, so a request that is logged prints them too.

@Serializable
data class AuthRegisterRequest(
    val username: String,
    val email: String,
    val password: String,
    val confirmPassword: String,
    /** "yyyy-MM-ddT00:00:00Z", from the day that was picked. */
    val dateOfBirth: String
) {
    override fun toString(): String = "AuthRegisterRequest(username=***, email=***, password=***, " +
        "confirmPassword=***, dateOfBirth=***)"
}

@Serializable
data class AuthLoginRequest(val email: String, val password: String) {
    override fun toString(): String = "AuthLoginRequest(email=***, password=***)"
}

@Serializable
data class AuthForgotPasswordRequest(val email: String) {
    override fun toString(): String = "AuthForgotPasswordRequest(email=***)"
}

@Serializable
data class AuthForgotPasswordResponse(val message: String, val resetCode: String? = null) {
    override fun toString(): String = "AuthForgotPasswordResponse(message=$message, resetCode=***)"
}

@Serializable
data class AuthResetPasswordRequest(val email: String, val code: String, val newPassword: String) {
    override fun toString(): String = "AuthResetPasswordRequest(email=***, code=***, newPassword=***)"
}

@Serializable
data class AuthLogoutRequest(val refreshToken: String) {
    override fun toString(): String = "AuthLogoutRequest(refreshToken=***)"
}

/** A new session. [expiresIn] and [refreshExpiresIn] are the lifetimes of the two tokens in seconds. */
@Serializable
data class AuthResponse(
    val token: String,
    @Serializable(UppercaseUuidSerializer::class)
    @JsonNames("user_id")
    val userId: UUID,
    @JsonNames("expires_in") val expiresIn: Int,
    @JsonNames("refresh_token") val refreshToken: String,
    @JsonNames("refresh_expires_in") val refreshExpiresIn: Int,
    val username: String,
    val email: String,
    /** Null if it cannot be read: no sign-in depends on it. */
    @Serializable(AuthDateSerializer::class)
    @JsonNames("date_of_birth")
    val dateOfBirth: Instant? = null
) {
    override fun toString(): String = "AuthResponse(token=***, userId=$userId, expiresIn=$expiresIn, " +
        "refreshToken=***, refreshExpiresIn=$refreshExpiresIn, username=***, email=***, " +
        "dateOfBirth=***)"
}

@Serializable
enum class AuthMfaChannel {
    @SerialName("email")
    EMAIL,

    @SerialName("sms")
    SMS
}

@Serializable
data class AuthMfaChallengeResponse(
    @Serializable(UppercaseUuidSerializer::class)
    @JsonNames("challenge_id")
    val challengeId: UUID,
    val channel: AuthMfaChannel,
    @JsonNames("masked_destination") val maskedDestination: String,
    @JsonNames("expires_in") val expiresIn: Int = 0,
    @JsonNames("resend_available_in") val resendAvailableIn: Int = 0
) {
    // Part of the e-mail address is left in the destination.
    override fun toString(): String = "AuthMfaChallengeResponse(challengeId=$challengeId, channel=$channel, " +
        "maskedDestination=***, expiresIn=$expiresIn, resendAvailableIn=$resendAvailableIn)"
}

@Serializable
data class AuthMfaVerifyRequest(
    @Serializable(UppercaseUuidSerializer::class)
    val challengeId: UUID,
    val code: String
) {
    override fun toString(): String = "AuthMfaVerifyRequest(challengeId=$challengeId, code=***)"
}

@Serializable
data class AuthMfaResendRequest(
    @Serializable(UppercaseUuidSerializer::class)
    val challengeId: UUID
)

@Serializable
enum class AuthLoginOutcomeStatus {
    @SerialName("authenticated")
    AUTHENTICATED,

    @SerialName("mfaRequired")
    MFA_REQUIRED
}

/** What a sign-in answers: a session in [auth], or the request for a code in [mfa]. */
@Serializable(AuthLoginOutcomeSerializer::class)
data class AuthLoginOutcome(
    val status: AuthLoginOutcomeStatus,
    val auth: AuthResponse? = null,
    val mfa: AuthMfaChallengeResponse? = null
)
