package org.norviq.core.network

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.norviq.core.common.SafeToReport
import org.norviq.core.model.ApiError
import org.norviq.core.model.ApiException

class ApiErrorInterceptorTest {
    @get:Rule
    internal val fixture = ClientFixture()

    @Test
    fun failedStatusBecomesTheParsedError() {
        fixture.api.onCall = {
            status(404, """{"error":true,"code":"not_found","reason":"Stock not found","requestId":"r1"}""")
        }

        assertEquals(ApiError.Http(404, "not_found", "Stock not found", "r1"), fixture.errorOf { item() })
    }

    /** Every error on the way that repeats the words of the server says what to report in their place. */
    @Test
    fun theWordsOfTheServerAreNotForCrashReports() {
        fixture.api.onCall = { status(422, """{"error":true,"code":"missing_price","reason":"No 1234.56 left"}""") }

        val failure = fixture.failureOf { item() }
        val errors = generateSequence<Throwable>(SessionException(failure)) { it.cause }.toList()

        val telling = errors.filter { "1234.56" in it.message.orEmpty() }
        assertEquals(listOf(SessionException::class, ApiException::class), telling.map { it::class })
        assertEquals(List(2) { "HTTP 422 missing_price" }, telling.map { (it as? SafeToReport)?.report })
    }

    @Test
    fun missingAiConsentHasItsOwnError() {
        fixture.api.onCall = { status(403, """{"error":true,"reason":"AI_CONSENT_REQUIRED"}""") }

        assertEquals(ApiError.AiConsentRequired("AI_CONSENT_REQUIRED"), fixture.errorOf { item() })
    }

    @Test
    fun errorWhoseBodyBreaksOffKeepsItsStatus() {
        fixture.api.onCall = {
            status(404, "cut off").newBuilder().setHeader("Content-Length", "1000").onResponseEnd(CLOSE).build()
        }

        assertEquals(ApiError.Http(404, null, "HTTP 404", null), fixture.errorOf { item() })
    }

    @Test
    fun refusedConnectionIsANetworkError() {
        fixture.api.stop()

        assertTrue(fixture.errorOf { create(Item(1)) } is ApiError.Network)
    }

    private companion object {
        val CLOSE = mockwebserver3.SocketEffect.CloseSocket()
    }
}
