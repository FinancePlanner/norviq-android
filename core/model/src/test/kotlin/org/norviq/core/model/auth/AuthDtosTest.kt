package org.norviq.core.model.auth

import java.time.Instant
import java.util.UUID
import kotlinx.serialization.SerializationException
import kotlinx.serialization.serializer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import org.norviq.core.model.NorviqJson
import org.norviq.core.model.decodeBareOrEnvelope

private const val USER = "11111111-1111-1111-1111-111111111111"
private const val CHALLENGE = "22222222-2222-2222-2222-222222222222"

/** The cases of `AuthHTTPClientTests.swift`, and the fallbacks of `AuthHTTPClient.swift`. */
class AuthDtosTest {
    private fun fixture(name: String): String =
        checkNotNull(javaClass.getResource("/auth/$name.json")) { "missing fixture $name" }.readText()

    private fun outcome(body: String) = NorviqJson.decodeFromString(serializer<AuthLoginOutcome>(), body)

    /** As Retrofit reads a reply. */
    private fun reply(body: String) = NorviqJson.decodeBareOrEnvelope(serializer<AuthLoginOutcome>(), body)

    private fun bare(dateOfBirth: String? = "\"2000-01-01T00:00:00Z\"") =
        """{"token":"token-123","userId":"$USER","expiresIn":3600,"refreshToken":"refresh-123",""" +
            """"refreshExpiresIn":86400,"username":"valid_user","email":"user@example.com"""" +
            dateOfBirth?.let { ""","dateOfBirth":$it""" }.orEmpty() + "}"

    private fun dateOfBirth(json: String?) = NorviqJson.decodeFromString(serializer<AuthResponse>(), bare(json))
        .dateOfBirth

    private fun response(dateOfBirth: Instant?) = AuthResponse(
        token = "token-123",
        userId = UUID.fromString(USER),
        expiresIn = 3600,
        refreshToken = "refresh-123",
        refreshExpiresIn = 86_400,
        username = "valid_user",
        email = "user@example.com",
        dateOfBirth = dateOfBirth
    )

    @Test
    fun aSignInIsRead() {
        val expected = AuthLoginOutcome(
            AuthLoginOutcomeStatus.AUTHENTICATED,
            auth = response(Instant.parse("2000-01-01T00:00:00Z"))
        )

        assertEquals(expected, outcome(fixture("login_authenticated")))
        assertEquals(expected, reply(fixture("login_authenticated")))
    }

    @Test
    fun aRequestForACodeIsRead() {
        val expected = AuthLoginOutcome(
            AuthLoginOutcomeStatus.MFA_REQUIRED,
            mfa = AuthMfaChallengeResponse(
                challengeId = UUID.fromString(CHALLENGE),
                channel = AuthMfaChannel.EMAIL,
                maskedDestination = "us•••@e•••.com",
                expiresIn = 300,
                resendAvailableIn = 30
            )
        )

        assertEquals(expected, outcome(fixture("login_mfa")))
        assertEquals(expected, reply(fixture("login_mfa")))
    }

    @Test
    fun anOutcomeInAnEnvelopeIsTheSame() {
        listOf("login_authenticated", "login_mfa").forEach {
            val wrapped = """{"data":${fixture(it)}}"""

            assertEquals(outcome(fixture(it)), outcome(wrapped))
            assertEquals(outcome(fixture(it)), reply(wrapped))
        }
    }

    @Test
    fun aBareSessionIsASignIn() {
        val expected = AuthLoginOutcome(
            AuthLoginOutcomeStatus.AUTHENTICATED,
            auth = response(Instant.parse("2000-01-01T00:00:00Z"))
        )

        listOf(
            bare(),
            """{"data":${bare()}}""",
            """{"status":"ok",${bare().drop(1)}""",
            """{"status":"authenticated",${bare().drop(1)}""",
            """{"status":"authenticated","data":${bare()}}"""
        ).forEach {
            assertEquals(it, expected, outcome(it))
            assertEquals(it, expected, reply(it))
        }
    }

    @Test
    fun theNamesOfAnOlderServerAreRead() {
        val body =
            """{"token":"token-123","user_id":"$USER","expires_in":3600,"refresh_token":"refresh-123",""" +
                """"refresh_expires_in":86400,"username":"valid_user","email":"user@example.com",""" +
                """"date_of_birth":"2006-01-01 00:00:00 +0000"}"""

        assertEquals(response(Instant.ofEpochSecond(1_136_073_600)), outcome(body).auth)
    }

    @Test
    fun theOtherNamesOfARequestForACodeAreRead() {
        val body =
            """{"kind":"MFAREQUIRED","challenge":{"challenge_id":"$CHALLENGE","channel":"email",""" +
                """"masked_destination":"x","expires_in":5,"resend_available_in":0}}"""

        val expected = AuthLoginOutcome(
            AuthLoginOutcomeStatus.MFA_REQUIRED,
            mfa = AuthMfaChallengeResponse(UUID.fromString(CHALLENGE), AuthMfaChannel.EMAIL, "x", 5, 0)
        )
        assertEquals(expected, outcome(body))
    }

    @Test
    fun whatIsNoOutcomeIsRefused() {
        listOf(
            """{"foo":1}""",
            """{"data":{"foo":1}}""",
            """{"status":"later"}""",
            """{"status":"authenticated"}""",
            """{"status":"mfaRequired"}""",
            """{"status":"mfaRequired","mfa":7}""",
            """{"status":"mfaRequired","mfa":"x"}""",
            """{"status":"mfaRequired","mfa":[]}""",
            // One envelope is opened, not two.
            """{"data":{"data":${bare()}}}""",
            "[]",
            "7"
        ).forEach {
            assertThrows(it, SerializationException::class.java) { outcome(it) }
            assertThrows(it, SerializationException::class.java) { reply(it) }
        }
    }

    /** iOS keeps such an answer as a request for a code, and fails the sign-in if it has no challenge at all. */
    @Test
    fun anAnswerThatWantsACodeIsNeverASignIn() {
        val fields = bare().drop(1)
        val unreadable = """"mfa":{"channel":"email","maskedDestination":"x"}"""

        listOf(
            """{"status":"mfaRequired",$fields""",
            """{"status":"mfaRequired","data":${bare()}}""",
            """{"data":{"status":"mfaRequired",$fields}""",
            """{"status":"mfaRequired","auth":${bare()}}""",
            """{"kind":"MFAREQUIRED",$fields""",
            """{"status":"mfaRequired",$unreadable,$fields""",
            """{"status":"ok","kind":"mfaRequired",$fields""",
            """{"status":"authenticated","kind":"mfaRequired","auth":${bare()}}"""
        ).forEach {
            assertThrows(it, SerializationException::class.java) { outcome(it) }
            assertThrows(it, SerializationException::class.java) { reply(it) }
        }
    }

    @Test
    fun aRequestForACodeBesideASessionLeavesTheSessionOut() {
        val challenge = """{"challengeId":"$CHALLENGE","channel":"email","maskedDestination":"x"}"""
        val expected = AuthLoginOutcome(
            AuthLoginOutcomeStatus.MFA_REQUIRED,
            mfa = AuthMfaChallengeResponse(UUID.fromString(CHALLENGE), AuthMfaChannel.EMAIL, "x")
        )

        listOf(
            """{"status":"mfaRequired","mfa":$challenge,${bare().drop(1)}""",
            """{"status":"mfaRequired","mfa":$challenge,"auth":${bare()}}""",
            """{"status":"mfaRequired","mfa":$challenge,"auth":{}}"""
        ).forEach {
            assertEquals(it, expected, outcome(it))
            assertEquals(it, expected, reply(it))
        }
    }

    /** From 1,000,000,000 on a number counts from 1970, below it from 2001, as in `AuthHTTPClient.swift`. */
    @Test
    fun aDateOfBirthIsReadInEveryForm() {
        mapOf(
            "1136073600" to "2006-01-01T00:00:00Z",
            "\"1136073600\"" to "2006-01-01T00:00:00Z",
            "817208130" to "2026-11-24T10:15:30Z",
            "\"817208130\"" to "2026-11-24T10:15:30Z",
            "\"2006-01-01T00:00:00Z\"" to "2006-01-01T00:00:00Z",
            "\"2006-01-01T00:00:00.500Z\"" to "2006-01-01T00:00:00.500Z",
            "\"2006-01-01T02:00:00+02:00\"" to "2006-01-01T00:00:00Z",
            "\"2006-01-01 02:00:00 +0200\"" to "2006-01-01T00:00:00Z",
            "\"2006-01-01\"" to "2006-01-01T00:00:00Z"
        ).forEach { assertEquals(it.key, Instant.parse(it.value), dateOfBirth(it.key)) }
    }

    @Test
    fun aNumberOfADateOfBirthCountsFrom1970FromABillionOn() {
        mapOf(
            "1000000000" to "2001-09-09T01:46:40Z",
            "-1000000000" to "1938-04-24T22:13:20Z",
            "999999999" to "2032-09-09T01:46:39Z",
            "-999999999" to "1969-04-24T22:13:21Z",
            "999999999.5" to "2032-09-09T01:46:39.500Z"
        ).forEach { assertEquals(it.key, Instant.parse(it.value), dateOfBirth(it.key)) }
    }

    @Test
    fun aDateOfBirthThatCannotBeReadIsLeftOut() {
        listOf(
            null,
            "null",
            "\"garbage\"",
            "\"2006-13-01\"",
            "\"2006-02-30 00:00:00 +0000\"",
            "true",
            "{}",
            "[]",
            "1e300",
            "\"1e999999999\""
        ).forEach { assertNull(it.toString(), dateOfBirth(it)) }
    }

    @Test
    fun aSignUpSendsItsFiveFields() {
        val request =
            AuthRegisterRequest("new_user", "new@example.com", "Password123", "Password123", "2006-01-01T00:00:00Z")

        assertEquals(
            """{"username":"new_user","email":"new@example.com","password":"Password123",""" +
                """"confirmPassword":"Password123","dateOfBirth":"2006-01-01T00:00:00Z"}""",
            NorviqJson.encodeToString(serializer<AuthRegisterRequest>(), request)
        )
    }

    @Test
    fun theOtherRequestsAreSentByTheNamesOfTheServer() {
        val challenge = UUID.fromString(CHALLENGE)

        assertEquals(
            """{"email":"user@example.com","password":"Password123"}""",
            NorviqJson.encodeToString(
                serializer<AuthLoginRequest>(),
                AuthLoginRequest("user@example.com", "Password123")
            )
        )
        assertEquals(
            """{"email":"user@example.com"}""",
            NorviqJson.encodeToString(
                serializer<AuthForgotPasswordRequest>(),
                AuthForgotPasswordRequest("user@example.com")
            )
        )
        assertEquals(
            """{"email":"user@example.com","code":"123456","newPassword":"Password123"}""",
            NorviqJson.encodeToString(
                serializer<AuthResetPasswordRequest>(),
                AuthResetPasswordRequest("user@example.com", "123456", "Password123")
            )
        )
        assertEquals(
            """{"refreshToken":"refresh-123"}""",
            NorviqJson.encodeToString(serializer<AuthLogoutRequest>(), AuthLogoutRequest("refresh-123"))
        )
        assertEquals(
            """{"challengeId":"$CHALLENGE","code":"123456"}""",
            NorviqJson.encodeToString(
                serializer<AuthMfaVerifyRequest>(),
                AuthMfaVerifyRequest(challenge, "123456")
            )
        )
        assertEquals(
            """{"challengeId":"$CHALLENGE"}""",
            NorviqJson.encodeToString(serializer<AuthMfaResendRequest>(), AuthMfaResendRequest(challenge))
        )
    }

    @Test
    fun theAnswerToAForgottenPasswordIsRead() {
        val body = """{"message":"If the account exists, a reset code has been sent."}"""

        assertEquals(
            AuthForgotPasswordResponse("If the account exists, a reset code has been sent."),
            NorviqJson.decodeFromString(serializer<AuthForgotPasswordResponse>(), body)
        )
    }

    @Test
    fun theStartOfAnOAuthSignInIsReadByEitherName() {
        listOf("authorizationURL", "authorizationUrl").forEach {
            val body = """{"flowId":"$CHALLENGE","$it":"https://x/authorize","expiresIn":600}"""

            assertEquals(
                it,
                OAuthStartResponse(UUID.fromString(CHALLENGE), "https://x/authorize", 600),
                NorviqJson.decodeFromString(serializer<OAuthStartResponse>(), body)
            )
        }
    }

    @Test
    fun theAppClientIsSentOnlyWhenThereIsOne() {
        fun sent(appClient: String?) = NorviqJson.encodeToString(
            serializer<OAuthStartRequest>(),
            OAuthStartRequest("https://x/cb", appClient)
        )

        assertEquals("""{"redirectURI":"https://x/cb"}""", sent(null))
        assertEquals("""{"redirectURI":"https://x/cb","appClient":"android-debug"}""", sent("android-debug"))
    }

    @Test
    fun anOAuthCodeIsSentByTheNamesOfTheServer() {
        val request = OAuthExchangeRequest(UUID.fromString(CHALLENGE), "code-123", "state-123", "https://x/cb")

        assertEquals(
            """{"flowId":"$CHALLENGE","code":"code-123","state":"state-123","redirectURI":"https://x/cb"}""",
            NorviqJson.encodeToString(serializer<OAuthExchangeRequest>(), request)
        )
    }

    @Test
    fun aProviderThatIsNotKnownIsLeftOutOfTheAccounts() {
        val body =
            """{"accounts":[{"provider":"apple","connected":true,"email":"user@example.com",""" +
                """"emailVerified":true,"connectedAt":"2026-01-02T03:04:05Z"},""" +
                """{"provider":"meta","connected":true,"emailVerified":true},""" +
                """null,"x",{"provider":"google"},""" +
                """{"provider":"x","connected":false,"emailVerified":false}]}"""

        val expected = listOf(
            OAuthLinkedAccount(
                OAuthProvider.APPLE,
                connected = true,
                email = "user@example.com",
                emailVerified = true,
                connectedAt = Instant.parse("2026-01-02T03:04:05Z")
            ),
            OAuthLinkedAccount(OAuthProvider.X, connected = false)
        )
        assertEquals(
            expected,
            NorviqJson.decodeFromString(serializer<OAuthLinkedAccountsResponse>(), body).accounts
        )
    }

    @Test
    fun accountsThatAreNotThereAreNone() {
        listOf("{}", """{"accounts":null}""").forEach {
            val decoded = NorviqJson.decodeFromString(serializer<OAuthLinkedAccountsResponse>(), it)

            assertEquals(it, OAuthLinkedAccountsResponse(), decoded)
        }
        assertThrows(SerializationException::class.java) {
            NorviqJson.decodeFromString(serializer<OAuthLinkedAccountsResponse>(), """{"accounts":{}}""")
        }
    }

    @Test
    fun theAnswerToALinkedAccountIsRead() {
        val body = """{"provider":"google","connected":true,"message":"Connected account linked."}"""

        assertEquals(
            OAuthLinkResponse(OAuthProvider.GOOGLE, connected = true, message = "Connected account linked."),
            NorviqJson.decodeFromString(serializer<OAuthLinkResponse>(), body)
        )
    }

    @Test
    fun aProviderHasItsNames() {
        assertEquals(
            listOf("apple" to "Apple", "google" to "Google", "x" to "X"),
            OAuthProvider.entries.map { it.wire to it.displayName }
        )
    }

    /** A request prints its body, for Retrofit keeps the arguments of a call on it. So a log can have all of this. */
    @Test
    fun nothingThatIsSecretOrPersonalIsPrinted() {
        val id = UUID.fromString(CHALLENGE)
        val personal = response(Instant.parse("2006-01-01T00:00:00Z"))
            .copy(token = "secret-1", refreshToken = "secret-2", username = "secret-3", email = "secret-4")
        listOf(
            AuthRegisterRequest("secret-1", "secret-2", "secret-3", "secret-4", "2006-01-01T00:00:00Z"),
            AuthLoginRequest("secret-1", "secret-2"),
            AuthForgotPasswordRequest("secret-1"),
            AuthForgotPasswordResponse("sent", "secret-1"),
            AuthResetPasswordRequest("secret-1", "secret-2", "secret-3"),
            AuthLogoutRequest("secret-1"),
            personal,
            AuthLoginOutcome(AuthLoginOutcomeStatus.AUTHENTICATED, auth = personal),
            AuthMfaChallengeResponse(id, AuthMfaChannel.EMAIL, "secret-1"),
            AuthLoginOutcome(
                AuthLoginOutcomeStatus.MFA_REQUIRED,
                mfa = AuthMfaChallengeResponse(id, AuthMfaChannel.EMAIL, "secret-1")
            ),
            AuthMfaVerifyRequest(id, "secret-1"),
            OAuthExchangeRequest(id, "secret-1", "secret-2", "https://x/cb"),
            OAuthStartResponse(id, "https://x/authorize?state=secret-1", 600),
            OAuthLinkedAccount(OAuthProvider.X, connected = true, email = "secret-1"),
            OAuthLinkedAccountsResponse(listOf(OAuthLinkedAccount(OAuthProvider.X, connected = true, "secret-1"))),
            OAuthLinkResponse(OAuthProvider.X, connected = true, email = "secret-1", message = "Linked.")
        ).forEach {
            val printed = it.toString()

            assertFalse(printed, "secret" in printed || "2006" in printed)
        }
    }

    @Test
    fun theIdOfAFlowIsNotPrinted() {
        val id = UUID.fromString(CHALLENGE)

        listOf(
            OAuthStartResponse(id, "https://x/authorize", 600),
            OAuthExchangeRequest(id, "code-123", "state-123", "https://x/cb")
        ).map { it.toString() }.forEach { assertTrue(it, "flowId=***" in it) }
    }

    @Test
    fun whatIsPrintedStillTellsWhatHappened() {
        assertEquals(
            "AuthResponse(token=***, userId=$USER, expiresIn=3600, refreshToken=***, refreshExpiresIn=86400, " +
                "username=***, email=***, dateOfBirth=***)",
            response(null).toString()
        )
        assertEquals(
            "OAuthLinkedAccount(provider=APPLE, connected=true, email=***, emailVerified=false, connectedAt=null)",
            OAuthLinkedAccount(OAuthProvider.APPLE, connected = true).toString()
        )
    }
}
