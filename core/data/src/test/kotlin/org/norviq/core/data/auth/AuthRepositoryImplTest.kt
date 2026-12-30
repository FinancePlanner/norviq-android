package org.norviq.core.data.auth

import java.time.LocalDate
import java.util.UUID
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.async
import kotlinx.coroutines.launch
import mockwebserver3.RecordedRequest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.norviq.core.common.AppEnvironment.PRODUCTION
import org.norviq.core.common.AppEnvironment.STAGING
import org.norviq.core.model.ApiError
import org.norviq.core.model.ApiException
import org.norviq.core.model.auth.AuthLoginOutcome
import org.norviq.core.model.auth.AuthLoginOutcomeStatus
import org.norviq.core.model.auth.AuthLogoutRequest
import org.norviq.core.model.auth.AuthMfaChallengeResponse
import org.norviq.core.model.auth.AuthMfaChannel
import org.norviq.core.model.auth.AuthResponse
import org.norviq.core.model.auth.OAuthExchangeRequest
import org.norviq.core.model.auth.OAuthProvider
import org.norviq.core.model.auth.OAuthStartResponse

private const val EMAIL = "user@example.com"
private const val PASSWORD = "Password123"
private const val CODE = "123456"
private const val CALLBACK = "https://api.example.com/v1/auth/oauth/google/callback"
private const val RESET_SENT = "If the account exists, a reset code has been sent."

private val USER = UUID.fromString("11111111-1111-1111-1111-111111111111")
private val CHALLENGE = UUID.fromString("22222222-2222-2222-2222-222222222222")
private val FLOW = UUID.fromString("abcdef00-3333-3333-3333-333333333333")

private const val SESSION =
    """{"token":"token-123","userId":"11111111-1111-1111-1111-111111111111","expiresIn":604800,""" +
        """"refreshToken":"refresh-123","refreshExpiresIn":2592000,"username":"valid_user",""" +
        """"email":"$EMAIL","dateOfBirth":"2006-01-01T00:00:00Z"}"""
private const val SIGNED_IN = """{"status":"authenticated","auth":$SESSION}"""
private const val CODE_REQUEST =
    """{"challengeId":"22222222-2222-2222-2222-222222222222","channel":"email",""" +
        """"maskedDestination":"u***@e***.com","expiresIn":300,"resendAvailableIn":30}"""
private const val WANTS_CODE = """{"status":"mfaRequired","mfa":$CODE_REQUEST}"""

/** What a wrong answer must not give away. */
private val SECRETS = listOf(EMAIL, "valid_user", PASSWORD, CODE, "token-123", "refresh-123", "code-123", "state-123")

/** The bodies of the server are those of `internal/features/identity` and `internal/httpx` in the backend. */
class AuthRepositoryImplTest {
    @get:Rule
    internal val server = AuthServer()
    private val challenge =
        AuthMfaChallengeResponse(CHALLENGE, AuthMfaChannel.EMAIL, "u***@e***.com", 300, 30)
    private val exchange = OAuthExchangeRequest(FLOW, "code-123", "state-123", CALLBACK)

    private fun RecordedRequest.assertIs(path: String, body: String, wantsCode: Boolean = false) {
        assertEquals("POST", method)
        assertEquals(path, url.encodedPath)
        assertNull(url.query)
        assertEquals(body, this.body?.utf8())
        assertNull("A call without a session", headers["Authorization"])
        assertEquals(
            if (wantsCode) setOf("ai-consent-v1", "mfa-auth-v1") else setOf("ai-consent-v1"),
            headers["X-StockPlan-Client-Capabilities"]?.split(", ")?.toSet()
        )
    }

    private fun error(status: Int, code: String, reason: String) =
        server.answer(status, """{"error":true,"code":"$code","reason":"$reason","requestId":"request-1"}""")

    /** What the three calls that can start a session have in common when they fail. */
    private fun assertFailsAsEveryCall(call: suspend AuthRepository.() -> Any) {
        server.answer(401, """{"error":true,"reason":"Invalid email or password"}""")
        server.failureOf(call).let {
            assertEquals(ApiError.Unauthorized("Invalid email or password"), it.error)
            assertEquals("Invalid email or password", it.message)
        }

        val words = "Please update the app to continue signing in."
        error(426, "request_failed", words)
        assertEquals(ApiError.Http(426, "request_failed", words, "request-1"), server.failureOf(call).error)

        server.disconnect()
        val lost = server.failureOf(call)
        assertTrue("$lost", lost.error is ApiError.Network)
        assertSaysNoSecret(lost)

        // Without a body there is no session either.
        server.answer(204)
        assertTrue(server.failureOf(call).error is ApiError.Decoding)
    }

    private fun assertIsUnreadable(answer: String, call: suspend AuthRepository.() -> Any) {
        server.answer(200, answer)
        val failure = server.failureOf(call)
        assertTrue("$answer gave $failure", failure.error is ApiError.Decoding)
        assertSaysNoSecret(failure)
    }

    private fun assertSaysNoSecret(failure: ApiException) {
        val said = failure.stackTraceToString() + failure.report + failure.error
        SECRETS.forEach { assertFalse("\"$it\" is in $said", it in said) }
    }

    @Test
    fun aSignInGivesTheSessionAndItsEnvironment() {
        server.answer(200, SIGNED_IN)

        val answer = server.run { server.repository.login(EMAIL, PASSWORD) }

        assertEquals(STAGING, answer.environment)
        assertEquals(AuthLoginOutcomeStatus.AUTHENTICATED, answer.value.status)
        assertEquals("token-123", answer.value.auth?.token)
        assertEquals(USER, answer.value.auth?.userId)
        assertNull(answer.value.mfa)
        server.request().assertIs("/v1/auth/login", """{"email":"$EMAIL","password":"$PASSWORD"}""", wantsCode = true)
    }

    @Test
    fun aSignInCanAskForACode() {
        server.answer(200, WANTS_CODE)

        assertEquals(
            AuthAnswer(AuthLoginOutcome(AuthLoginOutcomeStatus.MFA_REQUIRED, mfa = challenge), STAGING),
            server.run { server.repository.login(EMAIL, PASSWORD) }
        )
    }

    @Test
    fun anotherEnvironmentChosenWhileTheAnswerIsAwaitedChangesNothing() {
        listOf<Pair<String, suspend AuthRepository.() -> AuthAnswer<*>>>(
            SIGNED_IN to { login(EMAIL, PASSWORD) },
            SESSION to { verifyMfa(CHALLENGE, CODE) },
            SIGNED_IN to { oauthExchange(OAuthProvider.GOOGLE, exchange) }
        ).forEach { (body, call) ->
            server.environment = STAGING

            val answer =
                server.run {
                    val answer = async(start = CoroutineStart.UNDISPATCHED) { server.repository.call() }
                    server.request()
                    server.environment = PRODUCTION
                    server.answer(200, body)
                    answer.await()
                }

            assertEquals(STAGING, answer.environment)
        }
    }

    @Test
    fun theThreeSignInsFailAsEveryCall() {
        assertFailsAsEveryCall { login(EMAIL, PASSWORD) }
        assertFailsAsEveryCall { verifyMfa(CHALLENGE, CODE) }
        assertFailsAsEveryCall { oauthExchange(OAuthProvider.GOOGLE, exchange) }
    }

    /** Whoever asked has gone. As an [ApiException] it would be shown as a sign-in that failed. */
    @Test
    fun aCancelledSignInStaysACancellation() {
        var thrown: CancellationException? = null

        server.run {
            val asked = launch(start = CoroutineStart.UNDISPATCHED) {
                try {
                    server.repository.login(EMAIL, PASSWORD)
                } catch (e: CancellationException) {
                    thrown = e
                    throw e
                }
            }
            server.request()
            asked.cancel()
            asked.join()
        }

        assertNotNull("No answer has come, so it cannot have returned", thrown)
    }

    @Test
    fun anAnswerThatPromisesASessionAndHasNoneIsAnError() {
        val answers = listOf(
            """{"status":"authenticated"}""",
            """{"status":"authenticated","auth":null}""",
            """{"status":"authenticated","auth":${SESSION.replace("userId", "user")}}""",
            """{"status":"authenticated","mfa":$CODE_REQUEST}"""
        )
        answers.forEach { answer ->
            assertIsUnreadable(answer) { login(EMAIL, PASSWORD) }
            assertIsUnreadable(answer) { oauthExchange(OAuthProvider.GOOGLE, exchange) }
        }
    }

    /** Above all it is not a sign-in, even with a session beside it. */
    @Test
    fun anAnswerThatWantsACodeAndHasNoChallengeIsAnError() {
        val answers = listOf(
            """{"status":"mfaRequired"}""",
            """{"status":"mfaRequired","mfa":{"channel":"email","maskedDestination":"x"}}""",
            """{"status":"mfaRequired","auth":$SESSION}""",
            """{"status":"mfaRequired",${SESSION.drop(1)}"""
        )
        answers.forEach { answer ->
            assertIsUnreadable(answer) { login(EMAIL, PASSWORD) }
            assertIsUnreadable(answer) { oauthExchange(OAuthProvider.GOOGLE, exchange) }
        }
    }

    @Test
    fun aRightCodeGivesTheSession() {
        server.answer(200, SESSION)

        val answer = server.run { server.repository.verifyMfa(CHALLENGE, CODE) }

        assertEquals(STAGING, answer.environment)
        assertEquals("refresh-123", answer.value.refreshToken)
        server.request().assertIs(
            "/v1/auth/mfa/verify",
            """{"challengeId":"22222222-2222-2222-2222-222222222222","code":"$CODE"}""",
            wantsCode = true
        )
    }

    @Test
    fun aNewCodeComesWithANewWait() {
        server.answer(200, CODE_REQUEST)

        assertEquals(challenge, server.run { server.repository.resendMfa(CHALLENGE) })
        server.request().assertIs(
            "/v1/auth/mfa/resend",
            """{"challengeId":"22222222-2222-2222-2222-222222222222"}""",
            wantsCode = true
        )
    }

    private suspend fun AuthRepository.signUp() =
        register("valid_user", "new@example.com", "Password1!", "Password1!", LocalDate.of(2006, 1, 1))

    @Test
    fun aSignUpSendsTheDayThatWasPicked() {
        server.answer(201, """{"ok":true}""")

        server.run { server.repository.signUp() }

        server.request().assertIs(
            "/v1/auth/register",
            """{"username":"valid_user","email":"new@example.com","password":"Password1!",""" +
                """"confirmPassword":"Password1!","dateOfBirth":"2006-01-01T00:00:00Z"}"""
        )
    }

    /** What the server sends today. */
    @Test
    fun theSessionThatASignUpAnswersWithIsNotRead() {
        listOf(SESSION, "", "not JSON").forEach {
            server.answer(200, it)

            server.run { server.repository.signUp() }
        }
    }

    @Test
    fun aRefusedSignUpSaysWhy() {
        server.answer(409, """{"error":true,"reason":"Username already registered"}""")
        assertEquals("Username already registered", server.failureOf { signUp() }.message)

        server.answer(409, """{"error":"Email already in use"}""")
        assertEquals("Email already in use", server.failureOf { signUp() }.message)
    }

    @Test
    fun aForgottenPasswordAsksForACode() {
        listOf<Pair<String, suspend AuthRepository.() -> Any>>(
            "/v1/auth/forgot-password" to { forgotPassword(EMAIL) },
            "/v1/auth/resend-reset" to { resendResetCode(EMAIL) }
        ).forEach { (path, call) ->
            server.answer(500, "Internal Error")
            assertEquals("Internal Error", server.failureOf(call).message)
            server.request().assertIs(path, """{"email":"$EMAIL"}""")
        }
    }

    @Test
    fun theServerKeepsTheResetCodeToItself() {
        repeat(2) { server.answer(200, """{"message":"$RESET_SENT"}""") }

        val answers =
            server.run { listOf(server.repository.forgotPassword(EMAIL), server.repository.resendResetCode(EMAIL)) }

        answers.forEach {
            assertEquals(RESET_SENT, it.message)
            assertNull(it.resetCode)
        }
    }

    @Test
    fun aPasswordIsReset() {
        server.answer(204)

        server.run { server.repository.resetPassword(EMAIL, CODE, "Password456") }

        server.request().assertIs(
            "/v1/auth/reset-password",
            """{"email":"$EMAIL","code":"$CODE","newPassword":"Password456"}"""
        )
    }

    @Test
    fun aSignInWithAProviderStartsAtItsAddress() {
        val address = "https://accounts.example.com/authorize?state=state-123"
        mapOf(OAuthProvider.APPLE to "apple", OAuthProvider.GOOGLE to "google", OAuthProvider.X to "x")
            .forEach { (provider, name) ->
                server.answer(200, """{"flowId":"$FLOW","authorizationURL":"$address","expiresIn":600}""")

                assertEquals(
                    OAuthStartResponse(FLOW, address, 600),
                    server.run { server.repository.oauthStart(provider, CALLBACK, "android-debug") }
                )
                server.request().assertIs(
                    "/v1/auth/oauth/$name/start",
                    """{"redirectURI":"$CALLBACK","appClient":"android-debug"}"""
                )
            }
    }

    @Test
    fun aSignInWithAProviderEndsInASession() {
        server.answer(200, SIGNED_IN)

        val answer = server.run { server.repository.oauthExchange(OAuthProvider.X, exchange) }

        assertEquals(STAGING, answer.environment)
        assertEquals("token-123", answer.value.auth?.token)
        server.request().assertIs(
            "/v1/auth/oauth/x/exchange",
            """{"flowId":"ABCDEF00-3333-3333-3333-333333333333","code":"code-123","state":"state-123",""" +
                """"redirectURI":"$CALLBACK"}""",
            wantsCode = true
        )
    }

    /** No repository has it: signing out is the app's. */
    @Test
    fun aSignOutSendsTheRefreshToken() {
        server.answer(204)

        server.run { server.api.logout(AuthLogoutRequest("refresh-123")) }

        server.request().assertIs("/v1/auth/logout", """{"refreshToken":"refresh-123"}""")
    }

    /** OkHttp prints what Retrofit keeps on a request, which is the method and its arguments. */
    @Test
    fun aRequestCanBeLogged() {
        server.answer(200, SIGNED_IN)
        val signIn = server.sentBy { login(EMAIL, PASSWORD) }.toString()
        server.answer(200, SESSION)
        val signUp = server.sentBy { signUp() }.toString()

        assertTrue(signIn, "AuthApi.login() [AuthLoginRequest(" in signIn)
        assertTrue(signUp, "AuthApi.register() [AuthRegisterRequest(" in signUp)
        (SECRETS + "new@example.com" + "Password1!" + "2006").forEach {
            assertFalse("\"$it\" is in $signIn", it in signIn)
            assertFalse("\"$it\" is in $signUp", it in signUp)
        }
    }

    @Test
    fun anAnswerCanBeLogged() {
        val session = AuthResponse(
            token = "token-123",
            userId = USER,
            expiresIn = 1,
            refreshToken = "refresh-123",
            refreshExpiresIn = 1,
            username = "valid_user",
            email = EMAIL
        )

        assertEquals("AuthAnswer(value=***, environment=STAGING)", AuthAnswer(session, STAGING).toString())
    }
}
