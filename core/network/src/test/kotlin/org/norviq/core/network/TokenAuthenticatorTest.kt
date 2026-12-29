package org.norviq.core.network

import app.cash.turbine.test
import java.util.concurrent.atomic.AtomicInteger
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.norviq.core.common.AppEnvironment
import org.norviq.core.model.ApiError
import org.norviq.core.network.ClientFixture.Companion.NOW
import org.norviq.core.network.ClientFixture.Companion.tokens

class TokenAuthenticatorTest {
    @get:Rule
    internal val fixture = ClientFixture()
    private val api get() = fixture.api

    @Test
    fun a401IsRefreshedAndTheCallSentAgain() {
        api.expireAccessToken()

        assertEquals(Item(1), fixture.run { fixture.service.create(Item(4)) })

        val refresh = api.refreshes.single()
        assertEquals("POST", refresh.method)
        assertEquals("""{"refreshToken":"R1"}""", refresh.body?.utf8())
        assertEquals(listOf("Bearer A1", "Bearer A2"), api.authorizations)
        assertEquals("""{"id":4}""", api.calls.last().body?.utf8())
        assertEquals(tokens(generation = 2), fixture.store.current)
        assertEquals(0, fixture.invalidations)
    }

    @Test
    fun newExpiryCountsFromWhenTheReplyArrived() {
        api.expireAccessToken()
        api.onRefresh = { request ->
            fixture.time = NOW.plusSeconds(20)
            api.rotate(request)
        }

        fixture.run { fixture.service.item() }

        assertEquals(NOW.plusSeconds(920), fixture.store.current?.accessExpiresAt)
    }

    @Test
    fun another401AfterTheRefreshEndsTheSession() {
        api.onCall = { unauthorized() }

        assertEquals(ApiError.Unauthorized("Token expired"), fixture.errorOf { item() })
        assertEquals(1, api.refreshes.size)
        assertEquals(listOf("Bearer A1", "Bearer A2"), api.authorizations)
        assertNull(fixture.store.current)
        assertEquals(1, fixture.invalidations)
    }

    @Test
    fun another401CanBeTheAnswerOfTheCall() {
        api.onCall = { unauthorized() }

        assertNothingInvalidated {
            assertEquals(ApiError.Unauthorized("Token expired"), fixture.errorOf { link() })
        }
        assertEquals(1, api.refreshes.size)
        assertEquals(listOf("Bearer A1", "Bearer A2"), api.authorizations)
        assertEquals(tokens(generation = 2), fixture.store.current)
    }

    /** Somebody may be signed in while this call is made. It says nothing about their session. */
    @Test
    fun wrongPasswordIsTheAnswerOfASignIn() {
        api.onCall = { status(401, """{"error":true,"reason":"Invalid email or password"}""") }

        assertNothingInvalidated {
            assertEquals(ApiError.Unauthorized("Invalid email or password"), fixture.errorOf { login(Item(1)) })
        }
        assertEquals("/v1/auth/login", api.calls.single().target)
        assertEquals(listOf(null), api.authorizations)
        assertEquals(0, api.refreshes.size)
        assertEquals(tokens(), fixture.store.current)
    }

    private fun assertNothingInvalidated(block: () -> Unit) = fixture.run {
        fixture.events.invalidated.test {
            block()
            expectNoEvents()
        }
    }

    @Test
    fun a401AfterAnEarlyRefreshEndsTheSession() {
        fixture.run { fixture.store.write(tokens(expiresAt = NOW.plusSeconds(5))) }
        api.onCall = { unauthorized() }

        assertTrue(fixture.errorOf { item() } is ApiError.Unauthorized)
        assertEquals(1, api.refreshes.size)
        assertEquals(listOf("Bearer A2"), api.authorizations)
        assertNull(fixture.store.current)
        assertEquals(1, fixture.invalidations)
    }

    @Test
    fun oneRefreshIsAllACallGetsHoweverOftenItIsRetried() {
        // Refreshed early or after a 401; then a gateway error, and a 401 to the next attempt.
        listOf(NOW.plusSeconds(5), NOW.plusSeconds(900)).forEachIndexed { index, expiresAt ->
            fixture.run { fixture.store.write(tokens(expiresAt = expiresAt)) }
            api.onRefresh = { tokensResponse("A2", "R2") }
            val withA2 = AtomicInteger()
            api.onCall = { request ->
                val fresh = request.headers["Authorization"] == "Bearer A2"
                if (fresh && withA2.incrementAndGet() == 1) status(503) else unauthorized()
            }

            assertTrue(fixture.errorOf { item() } is ApiError.Unauthorized)
            assertEquals(2, withA2.get())
            assertEquals(index + 1, api.refreshes.size)
            assertNull(fixture.store.current)
            assertEquals(index + 1, fixture.invalidations)
        }
    }

    @Test
    fun refusedRefreshEndsTheSessionWithoutARetry() {
        listOf(400, 401).forEachIndexed { index, code ->
            fixture.run { fixture.store.write(tokens()) }
            api.onCall = { unauthorized() }
            api.onRefresh = { status(code) }

            assertTrue("$code", fixture.errorOf { item() } is ApiError.Unauthorized)
            assertEquals("$code", index + 1, api.refreshes.size)
            assertEquals("$code", index + 1, api.calls.size)
            assertNull("$code", fixture.store.current)
            assertEquals("$code", index + 1, fixture.invalidations)
        }
    }

    @Test
    fun refreshThatFailsForAnotherReasonKeepsTheSession() {
        api.expireAccessToken()
        listOf(302, 403, 404, 429, 500, 503).forEach { code ->
            api.onRefresh = { status(code) }

            assertEquals(ApiError.Http(code, null, "HTTP $code", null), fixture.errorOf { item() })
            assertEquals(tokens(), fixture.store.current)
        }
        api.onRefresh = { disconnect() }
        assertTrue(fixture.errorOf { item() } is ApiError.Network)
        assertEquals(tokens(), fixture.store.current)
        assertEquals(0, fixture.invalidations)
    }

    @Test
    fun nextCallMayRefreshAgainAfterAFailedRefresh() {
        api.expireAccessToken()
        api.onRefresh = { status(503) }
        fixture.errorOf { item() }
        api.onRefresh = api::rotate

        assertEquals(Item(1), fixture.run { fixture.service.item() })
        assertEquals(2, api.refreshes.size)
        assertEquals("R2", fixture.store.current?.refreshToken)
    }

    @Test
    fun unreadableRefreshReplyKeepsTheSessionAndStaysSecret() {
        api.expireAccessToken()
        val bodies =
            listOf(
                """{"token":"secret-token","refreshToken":"secret-token"}""",
                """{"token":"secret-token","refreshToken":"secret-token","expiresIn":"soon"}""",
                """{"token":"","refreshToken":"secret-token","expiresIn":900}""",
                """{"token":"secret-token","refreshToken":" ","expiresIn":900}""",
                "secret-token",
                // Not fit for a header.
                """{"token":"secret-token x","refreshToken":"secret-token","expiresIn":900}""",
                """{"token":"secret-token","refreshToken":"secret-token\n","expiresIn":900}""",
                """{"token":"secret-token\u00e9","refreshToken":"secret-token","expiresIn":900}"""
            )
        bodies.forEach { body ->
            api.onRefresh = { status(200, body) }
            val error = fixture.errorOf { item() }

            assertTrue(body, error is ApiError.Decoding)
            assertTrue("$error", "secret-token" !in "$error")
            assertEquals(body, tokens(), fixture.store.current)
        }
        assertEquals(0, fixture.invalidations)
    }

    @Test
    fun refreshReplyIsReadInsideAnEnvelopeToo() {
        api.expireAccessToken()
        api.onRefresh = { request ->
            api.rotate(request)
            status(200, """{"data":{"token":"A2","refreshToken":"R2","expiresIn":900}}""")
        }

        fixture.run { fixture.service.item() }

        assertEquals(tokens(generation = 2), fixture.store.current)
    }

    @Test
    fun refreshIsNotRedirected() {
        api.expireAccessToken()
        api.onRefresh = {
            status(307).newBuilder().setHeader("Location", fixture.other.url(REFRESH_PATH)).build()
        }

        assertEquals(307, (fixture.errorOf { item() } as ApiError.Http).status)
        assertEquals(0, fixture.other.refreshes.size)
        assertEquals(tokens(), fixture.store.current)
    }

    @Test
    fun refreshIsSentOnlyOnce() {
        // A resent refresh would present a spent token, and its 401 would end a good session.
        api.expireAccessToken()
        val instantRetry = status(503).newBuilder().setHeader("Retry-After", "0").build()
        listOf(disconnect(), status(408), instantRetry).forEachIndexed { index, failure ->
            api.onRefresh = { failure }
            fixture.errorOf { item() }
            assertEquals(index + 1, api.refreshes.size)
        }
    }

    @Test
    fun statusesOtherThan401NeverTouchTheSession() {
        listOf(400, 403, 404, 409, 422, 500).forEach { code ->
            api.onCall = { status(code) }
            assertEquals(code, (fixture.errorOf { create(Item(1)) } as ApiError.Http).status)
        }

        assertEquals(tokens(), fixture.store.current)
        assertEquals(0, api.refreshes.size)
        assertEquals(0, fixture.invalidations)
    }

    @Test
    fun refreshGoesToTheEnvironmentThatIssuedTheTokens() {
        api.expireAccessToken()
        api.onRefresh = { request ->
            fixture.environment = AppEnvironment.PRODUCTION
            api.rotate(request)
        }

        // The user switched in the middle: the new tokens are kept for STAGING, and the call is over.
        assertTrue(fixture.errorOf { item() } is ApiError.Unauthorized)
        assertEquals(tokens(generation = 2), fixture.store.current)
        assertEquals(1, api.calls.size)
        assertEquals(0, fixture.other.refreshes.size + fixture.other.calls.size)
        assertEquals(0, fixture.invalidations)
    }
}
