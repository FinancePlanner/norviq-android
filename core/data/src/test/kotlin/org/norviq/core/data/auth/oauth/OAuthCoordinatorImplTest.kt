package org.norviq.core.data.auth.oauth

import android.net.Uri
import java.util.UUID
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.async
import kotlinx.coroutines.runBlocking
import mockwebserver3.RecordedRequest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.norviq.core.common.AppEnvironment.PRODUCTION
import org.norviq.core.common.AppEnvironment.STAGING
import org.norviq.core.data.auth.AccountLinkingApi
import org.norviq.core.data.auth.AuthServer
import org.norviq.core.data.auth.SignInOrigin.LOGIN
import org.norviq.core.data.auth.SignInOrigin.QUESTIONNAIRE
import org.norviq.core.data.auth.oauth.OAuthException.Kind
import org.norviq.core.data.security.AppLockResult
import org.norviq.core.data.security.FakePhone
import org.norviq.core.data.security.comeBack
import org.norviq.core.datastore.PendingOAuthFlow
import org.norviq.core.datastore.PendingOAuthFlow.Purpose
import org.norviq.core.model.ApiError
import org.norviq.core.model.ApiException
import org.norviq.core.model.auth.AuthLoginOutcomeStatus
import org.norviq.core.model.auth.OAuthExchangeRequest
import org.norviq.core.model.auth.OAuthProvider
import org.norviq.core.model.auth.OAuthProvider.APPLE
import org.norviq.core.model.auth.OAuthProvider.GOOGLE
import org.norviq.core.model.auth.OAuthProvider.X
import org.norviq.core.model.auth.OAuthStartResponse
import org.norviq.core.network.UnauthorizedIsAnswer
import org.robolectric.RobolectricTestRunner

/** What a flow sends and what comes of it. Who may finish it is in [PendingFlowsTest]. Robolectric is for `Uri`. */
@RunWith(RobolectricTestRunner::class)
class OAuthCoordinatorImplTest {
    @get:Rule
    internal val server = AuthServer()
    private val app by lazy { OAuthProcess(server) }

    private fun RecordedRequest.assertIs(path: String, body: String) {
        assertEquals("POST", method)
        assertEquals(path, url.encodedPath)
        assertEquals(body, this.body?.utf8())
    }

    private fun RecordedRequest.wantsCode() = "mfa-auth-v1" in headers["X-StockPlan-Client-Capabilities"].orEmpty()

    private fun startBody(provider: OAuthProvider) =
        """{"redirectURI":"${callbackOf(provider)}","appClient":"android-debug"}"""

    private fun exchangeBody(provider: OAuthProvider) =
        """{"flowId":"$FLOW","code":"abc","state":"xyz","redirectURI":"${callbackOf(provider)}"}"""

    private fun signIn() = server.run { app.coordinator.signIn(APPLE, LOGIN) }

    private fun resume(callback: String = CALLBACK, app: OAuthProcess = this.app): ResumeResult =
        server.run { app.coordinator.resumePending(Uri.parse(callback)) }

    /** The one before has left [flow]. */
    private fun nextProcess(flow: PendingOAuthFlow) = OAuthProcess(server).apply { store.flow = flow }

    private fun kindOf(call: () -> Any): Kind = assertThrows(OAuthException::class.java) { call() }.kind

    private fun kindOf(result: ResumeResult): Kind = ((result as ResumeResult.Failed).error as OAuthException).kind

    @Test
    fun aSignInGoesToTheProviderAndComesBack() {
        OAuthProvider.entries.forEach { provider ->
            server.answer(200, STARTED)
            server.answer(200, SIGNED_IN)

            val answer = server.run { app.coordinator.signIn(provider, LOGIN) }

            assertEquals(STAGING, answer.environment)
            assertEquals(AuthLoginOutcomeStatus.AUTHENTICATED, answer.value.status)
            assertEquals("token-123", answer.value.auth?.token)
            server.request().run {
                assertIs("/v1/auth/oauth/${provider.wire}/start", startBody(provider))
                assertFalse(wantsCode())
                assertNull(headers["Authorization"])
            }
            server.request().run {
                assertIs("/v1/auth/oauth/${provider.wire}/exchange", exchangeBody(provider))
                assertTrue(wantsCode())
                assertNull(headers["Authorization"])
            }
            assertNull(app.store.flow)
        }
        assertEquals(List(3) { AUTHORIZE }, app.browser.opened)
    }

    @Test
    fun theRedirectAddressHasOneSlashAfterTheHost() {
        listOf("https://api.example.com", "https://api.example.com/").forEach {
            assertEquals("https://api.example.com/v1/auth/oauth/apple/callback", redirectUri(it, APPLE))
        }
    }

    /** By the time the browser is open. The process can end from then on. */
    @Test
    fun theFlowIsSavedWithWhereItBegan() {
        val saved = mutableListOf<PendingOAuthFlow?>()
        app.browser.user = {
            saved += app.store.flow
            Uri.parse(CALLBACK)
        }
        repeat(2) {
            server.answer(200, STARTED)
            server.answer(200, SIGNED_IN)
        }
        server.answer(200, STARTED)
        server.answer(200, LINKED)

        server.run {
            app.coordinator.signIn(APPLE, QUESTIONNAIRE)
            app.coordinator.signIn(APPLE, LOGIN)
            app.coordinator.link(GOOGLE)
        }

        val login = PendingOAuthFlow(
            flowId = FLOW.lowercase(),
            provider = APPLE,
            redirectUri = callbackOf(APPLE),
            purpose = Purpose.LOGIN,
            startedAtEpochSec = app.time.epochSecond,
            fromQuestionnaire = true
        )
        val link = login.copy(
            provider = GOOGLE,
            redirectUri = callbackOf(GOOGLE),
            purpose = Purpose.LINK,
            fromQuestionnaire = false
        )
        assertEquals(listOf(login, login.copy(fromQuestionnaire = false), link), saved)
        assertNull(app.store.flow)
    }

    @Test
    fun aLinkIsMadeInTheSession() {
        server.answer(200, STARTED)
        server.answer(200, LINKED)

        val linked = server.run { app.coordinator.link(GOOGLE) }

        assertTrue(linked.connected)
        listOf(
            "/v1/auth/oauth/google/link/start" to startBody(GOOGLE),
            "/v1/auth/oauth/google/link/exchange" to exchangeBody(GOOGLE)
        ).forEach { (path, body) ->
            server.request().run {
                assertIs(path, body)
                assertEquals("Bearer A1", headers["Authorization"])
            }
        }
    }

    /** A wrong state is answered with a 401 too. The list is an ordinary call. */
    @Test
    fun aRefusedLinkIsNotTheEndOfTheSession() {
        val marked = AccountLinkingApi::class.java.declaredMethods
            .associate { it.name to it.isAnnotationPresent(UnauthorizedIsAnswer::class.java) }

        assertEquals(mapOf("identities" to false, "linkStart" to true, "linkExchange" to true), marked)
    }

    @Test
    fun aRefusedStartOpensNoBrowser() {
        server.answer(400, """{"error":true,"reason":"Unknown OAuth app client"}""")

        val refused = assertThrows(ApiException::class.java) { signIn() }

        assertEquals("Unknown OAuth app client", refused.message)
        assertEquals(emptyList<String>(), app.browser.opened)
    }

    @Test
    fun onlyASecureAddressIsOpened() {
        listOf(
            "",
            "not a url",
            "http://accounts.example.com/authorize",
            "https:",
            "https:accounts.example.com",
            "https:///authorize",
            "//accounts.example.com/authorize",
            "javascript:alert(1)",
            "file:///sdcard/page.html",
            "intent://accounts.example.com#Intent;scheme=https;end"
        ).forEach {
            server.answer(200, STARTED.replace(AUTHORIZE, it))

            assertEquals(it, Kind.INVALID_AUTHORIZATION_URL, kindOf { signIn() })
        }
        assertEquals(emptyList<String>(), app.browser.opened)
        assertNull(app.store.flow)
    }

    private val wrongAddresses = listOf(
        "org.norviq.app://oauth/callback?code=abc&state=xyz",
        "norviqa://oauth/callback?code=abc&state=xyz",
        "https://oauth/callback?code=abc&state=xyz",
        "$SCHEME://oauth.example.com/callback?code=abc&state=xyz",
        "$SCHEME://user@oauth/callback?code=abc&state=xyz",
        "$SCHEME://oauth:80/callback?code=abc&state=xyz",
        "$SCHEME://oauth/bank-callback?code=abc&state=xyz",
        "$SCHEME://oauth/callback/?code=abc&state=xyz",
        "$SCHEME://oauth?code=abc&state=xyz",
        "$SCHEME:/callback?code=abc&state=xyz",
        "$SCHEME:oauth/callback?code=abc&state=xyz",
        "/callback?code=abc&state=xyz",
        "$SCHEME://oauth/other?error=access_denied&state=xyz",
        ""
    )

    private val withoutCode = listOf(
        "state=xyz" to Kind.MISSING_CODE,
        "code=&state=xyz" to Kind.MISSING_CODE,
        "code=%20%20&state=xyz" to Kind.MISSING_CODE,
        "" to Kind.MISSING_CODE,
        "code=abc" to Kind.MISSING_STATE,
        "code=abc&state=%20" to Kind.MISSING_STATE,
        "error=access_denied&state=xyz" to Kind.DENIED,
        "error=access_denied&code=abc&state=xyz" to Kind.DENIED
    )

    @Test
    fun aCallbackWithoutCodeOrStateSaysWhy() {
        withoutCode.forEach { (query, kind) ->
            app.browser.user = { Uri.parse("$SCHEME://oauth/callback?$query") }
            server.answer(200, STARTED)

            assertEquals(query, kind, kindOf { signIn() })
            assertNull(app.store.flow)
        }
        assertEquals("Only the starts", withoutCode.size, server.requests)
    }

    @Test
    fun onlyOurOwnAddressIsACallback() {
        wrongAddresses.forEach {
            app.browser.user = { Uri.parse(it) }
            server.answer(200, STARTED)

            assertEquals(it, Kind.INVALID_CALLBACK, kindOf { signIn() })
        }
        assertEquals("Only the starts", wrongAddresses.size, server.requests)
    }

    @Test
    fun aUserWhoComesBackWithoutSigningInHasCancelled() {
        app.browser.user = { throw OAuthException(Kind.CANCELLED) }
        server.answer(200, STARTED)

        assertEquals(Kind.CANCELLED, kindOf { signIn() })

        assertEquals("Only the start", 1, server.requests)
        assertNull(app.store.flow)
    }

    @Test
    fun aRefusedExchangeSaysWhyAndEndsTheFlow() {
        server.answer(200, STARTED)
        server.answer(409, """{"error":true,"reason":"ACCOUNT_EXISTS_LINK_REQUIRED"}""")

        val refused = assertThrows(ApiException::class.java) { signIn() }

        assertEquals("ACCOUNT_EXISTS_LINK_REQUIRED", refused.message)
        assertNull(app.store.flow)
    }

    /** On the real lock. 45 seconds away would lock it otherwise. */
    @Test
    fun theTimeInTheBrowserLocksNothing() = runBlocking {
        val phone = FakePhone()
        val lock = phone.startOpen()
        val app = OAuthProcess(server, lock = lock)
        app.browser.user = {
            phone.run { lock.beAwayFor(45.seconds) }
            assertEquals(AppLockResult.NOT_REQUIRED, lock.comeBack())
            Uri.parse(CALLBACK)
        }
        server.answer(200, STARTED)
        server.answer(200, LINKED)

        app.coordinator.link(GOOGLE)

        phone.run { lock.beAwayFor(45.seconds) }
        assertEquals("And only that time", AppLockResult.LOCKED, lock.comeBack())
    }

    @Test
    fun theNextProcessFinishesASignIn() {
        listOf(true to QUESTIONNAIRE, false to LOGIN).forEach { (fromQuestionnaire, origin) ->
            val app = nextProcess(flowOf(Purpose.LOGIN, fromQuestionnaire))
            server.answer(200, SIGNED_IN)

            val result = resume(app = app) as ResumeResult.SignedIn

            assertEquals(origin, result.origin)
            assertEquals(X, result.provider)
            assertEquals(STAGING, result.answer.environment)
            assertEquals("token-123", result.answer.value.auth?.token)
            server.request().assertIs("/v1/auth/oauth/x/exchange", exchangeBody(X))
            assertNull(app.store.flow)
        }
    }

    @Test
    fun theNextProcessFinishesALink() {
        app.store.flow = flowOf(Purpose.LINK, provider = GOOGLE)
        server.answer(200, LINKED)

        assertEquals(GOOGLE, (resume() as ResumeResult.Linked).response.provider)

        server.request().assertIs("/v1/auth/oauth/google/link/exchange", exchangeBody(GOOGLE))
        assertNull(app.store.flow)
    }

    @Test
    fun withoutAFlowThereIsNothingToFinish() {
        (wrongAddresses + CALLBACK).forEach { assertEquals(ResumeResult.NoPendingFlow, resume(it)) }

        assertEquals(0, server.requests)
    }

    @Test
    fun anExchangeThatFailsEndsTheSavedFlow() {
        listOf<Pair<() -> Unit, (ApiError) -> Boolean>>(
            { server.answer(401, """{"error":true,"reason":"OAuth state mismatch"}""") }
                to { it == ApiError.Unauthorized("OAuth state mismatch") },
            { server.disconnect() } to { it is ApiError.Network }
        ).forEach { (answer, isRight) ->
            val app = nextProcess(flowOf(Purpose.LOGIN))
            answer()

            val result = resume(app = app) as ResumeResult.Failed

            assertTrue("$result", isRight((result.error as ApiException).error))
            assertEquals(X, result.provider)
            assertNull(app.store.flow)
        }
    }

    /** The user is to be told which provider to link, and that is known to nobody but the flow. */
    @Test
    fun anAccountThatHasToBeLinkedSaysToWhom() {
        listOf(X, GOOGLE).forEach { provider ->
            server.answer(409, """{"error":true,"reason":"ACCOUNT_EXISTS_LINK_REQUIRED"}""")

            val result = resume(app = nextProcess(flowOf(Purpose.LOGIN, provider = provider))) as ResumeResult.Failed

            assertEquals("ACCOUNT_EXISTS_LINK_REQUIRED", result.error.message)
            assertEquals(provider, result.provider)
        }
    }

    /** Any app can send one of these. The real one may still come. */
    @Test
    fun anAddressThatIsNoCallbackLeavesTheSavedFlowAlone() {
        val flow = flowOf(Purpose.LOGIN)
        app.store.flow = flow
        val unfit = wrongAddresses.map { it to Kind.INVALID_CALLBACK } +
            withoutCode.filter { (_, kind) -> kind != Kind.DENIED }
                .map { (query, kind) -> "$SCHEME://oauth/callback?$query" to kind }

        unfit.forEach { (address, kind) -> assertEquals(address, kind, kindOf(resume(address))) }

        assertEquals(flow, app.store.flow)
        assertEquals(0, server.requests)
        server.answer(200, SIGNED_IN)
        assertTrue(resume() is ResumeResult.SignedIn)
    }

    @Test
    fun aRefusalByTheProviderEndsTheSavedFlow() {
        app.store.flow = flowOf(Purpose.LOGIN)

        val refused = resume("$SCHEME://oauth/callback?error=access_denied&state=xyz")

        assertEquals(Kind.DENIED, kindOf(refused))
        assertEquals(X, (refused as ResumeResult.Failed).provider)
        assertNull(app.store.flow)
        assertEquals(0, server.requests)
    }

    /** Its message would have the ID in it. */
    @Test
    fun aSavedFlowWithoutARightIdIsOver() {
        app.store.flow = flowOf(Purpose.LOGIN).copy(flowId = "no-id")

        assertEquals(Kind.CANCELLED, kindOf(resume()))

        assertNull(app.store.flow)
        assertEquals(0, server.requests)
    }

    @Test
    fun anotherEnvironmentChosenDuringTheStartOpensNoBrowser() {
        val kind = server.run {
            val asked = async(start = CoroutineStart.UNDISPATCHED) {
                try {
                    app.coordinator.signIn(APPLE, LOGIN)
                    null
                } catch (e: OAuthException) {
                    e.kind
                }
            }
            server.request()
            server.environment = PRODUCTION
            server.answer(200, STARTED)
            asked.await()
        }

        assertEquals(Kind.UNABLE_TO_START, kind)
        assertEquals(emptyList<String>(), app.browser.opened)
    }

    @Test
    fun anotherEnvironmentChosenInTheBrowserCallsTheFlowOff() {
        app.browser.user = {
            server.environment = PRODUCTION
            Uri.parse(CALLBACK)
        }
        server.answer(200, STARTED)

        assertEquals(Kind.CANCELLED, kindOf { signIn() })

        assertEquals("Only the start", 1, server.requests)
        assertNull(app.store.flow)
    }

    @Test
    fun aSavedFlowOfAnotherEnvironmentIsOver() {
        app.store.flow = flowOf(Purpose.LOGIN)
        server.environment = PRODUCTION

        assertEquals(Kind.CANCELLED, kindOf(resume()))

        assertEquals(0, server.requests)
        assertNull(app.store.flow)
    }

    /** The code and the state are those that are really sent, and the storage fails with the ID in its message. */
    @Test
    fun nothingOfAFlowIsPrinted() {
        val secret = "$SCHEME://oauth/callback?code=code-123&state=state-123"
        app.browser.user = { Uri.parse(secret) }
        app.store.failOn("clear")
        server.answer(200, STARTED)
        server.answer(401, """{"error":true,"reason":"OAuth state mismatch"}""")
        val refused = assertThrows(ApiException::class.java) { signIn() }
        val next = nextProcess(flowOf(Purpose.LOGIN)).apply { store.failOn("clear") }
        server.disconnect()
        val failed = resume(secret, next) as ResumeResult.Failed
        val id = UUID.fromString(FLOW)

        server.request()
        repeat(2) {
            val sent = server.request().body?.utf8().orEmpty()
            assertTrue("The secrets are in use", listOf(FLOW, "code-123", "state-123").all(sent::contains))
        }
        listOf(app, next).forEach { assertFalse("Something was logged", it.log.isEmpty()) }
        val texts = listOf(
            flowOf(Purpose.LOGIN),
            OAuthStartResponse(id, AUTHORIZE, 600),
            OAuthExchangeRequest(id, "code-123", "state-123", callbackOf(X)),
            OAuthGrant("code-123", "state-123"),
            OAuthServer.Start(id, AUTHORIZE, callbackOf(X)),
            failed,
            failed.error.stackTraceToString(),
            refused.stackTraceToString(),
            OAuthException(Kind.DENIED).stackTraceToString(),
            app.log,
            next.log
        ).map { it.toString() }

        texts.forEach { text -> SECRETS.forEach { assertFalse("\"$it\" is in $text", it in text) } }
    }
}
