package org.norviq.core.network

import java.io.IOException
import java.net.InetAddress
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.delay
import kotlinx.coroutines.runInterruptible
import mockwebserver3.MockResponse
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.norviq.core.model.ApiError
import org.norviq.core.model.ApiException

class RetryInterceptorTest {
    @get:Rule
    internal val fixture = ClientFixture()

    /** Answers with [responses] in order, then with 200. */
    private fun answer(vararg responses: MockResponse) {
        val next = AtomicInteger()
        fixture.api.onCall = { responses.getOrNull(next.getAndIncrement()) ?: item() }
    }

    private val attempts get() = fixture.api.calls.size

    @Test
    fun getIsTriedThreeTimesWithGrowingPauses() {
        listOf(502, 503, 504).forEach { code ->
            val before = attempts
            fixture.pauses.clear()
            answer(status(code), status(code))

            assertEquals(Item(1), fixture.run { fixture.service.item() })

            assertEquals(3, attempts - before)
            assertEquals(2, fixture.pauses.size)
            assertTrue("${fixture.pauses}", fixture.pauses[0] in 800L..960L)
            assertTrue("${fixture.pauses}", fixture.pauses[1] in 1_600L..1_920L)
        }
    }

    @Test
    fun getGivesUpAfterTheThirdAttempt() {
        answer(status(503), status(503), status(503))

        assertEquals(503, (fixture.errorOf { item() } as ApiError.Http).status)
        assertEquals(3, attempts)
    }

    @Test
    fun getIsRetriedAfterATransportError() {
        answer(disconnect())

        assertEquals(Item(1), fixture.run { fixture.service.item() })
        assertEquals(2, attempts)
    }

    @Test
    fun redirectLoopIsNotRetried() {
        fixture.api.onCall = { status(302).newBuilder().setHeader("Location", "/v1/item").build() }

        assertTrue(fixture.errorOf { item() } is ApiError.Network)
        assertEquals(emptyList<Long>(), fixture.pauses)
    }

    @Test
    fun otherStatusesAreNotRetried() {
        listOf(400, 403, 404, 408, 429, 500, 501).forEach { code ->
            val before = attempts
            answer(status(code))

            assertEquals(code, (fixture.errorOf { item() } as ApiError.Http).status)
            assertEquals("$code", 1, attempts - before)
        }
    }

    @Test
    fun postIsNeverRetried() {
        // The first call leaves a connection open: OkHttp resends by itself only on one of those.
        answer(item(), status(503), disconnect(), status(408), instant503())
        fixture.run { fixture.service.create(Item(1)) }

        assertTrue(fixture.errorOf { create(Item(1)) } is ApiError.Http)
        assertEquals(2, attempts)
        assertTrue(fixture.errorOf { create(Item(1)) } is ApiError.Network)
        assertEquals(3, attempts)
        assertTrue(fixture.errorOf { create(Item(1)) } is ApiError.Http)
        assertEquals(4, attempts)
        assertTrue(fixture.errorOf { create(Item(1)) } is ApiError.Http)
        assertEquals(5, attempts)
        assertEquals(emptyList<Long>(), fixture.pauses)
    }

    @Test
    fun serverAskingForAnInstantRetryGetsNoExtraAttempts() {
        answer(instant503(), instant503(), instant503())

        assertEquals(503, (fixture.errorOf { item() } as ApiError.Http).status)
        assertEquals(3, attempts)
    }

    @Test
    fun unreachableAddressStillFallsBackToTheNextOne() {
        // OkHttp's own retries are off; trying the host's other addresses, as with broken IPv6, must not be.
        // 127.0.0.2 is refused on Linux and unanswered on macOS.
        answer(item())
        val addresses = listOf("127.0.0.2", "127.0.0.1").map(InetAddress::getByName)
        val url = fixture.api.url("/v1/item").newBuilder().host("api.test").build()
        val client = fixture.client.newBuilder().dns { addresses }.build()
        val post = Request.Builder().url(url).post("{}".toRequestBody()).build()

        client.newCall(post).execute().use { assertEquals(200, it.code) }

        assertEquals(1, attempts)
    }

    @Test
    fun cancelledCallIsNotRetried() {
        answer(status(503))
        val call = fixture.service.itemCall()
        fixture.onPause = { call.cancel() }

        val error = assertThrows(IOException::class.java) { call.execute() }

        assertFalse("A cancelled call did not fail on the network", error is ApiException)
        assertEquals(1, attempts)
    }

    @Test
    fun cancelledCallStopsItsPause() {
        answer(status(503))
        val call = fixture.service.itemCall()
        fixture.onPause = {
            call.cancel()
            // As long as it takes; the test fails if nobody cuts it short.
            delay(5 * 60_000L)
        }

        val error = assertThrows(IOException::class.java) { fixture.run { runInterruptible { call.execute() } } }

        assertFalse("A cancelled call did not fail on the network", error is ApiException)
        assertEquals(1, attempts)
    }

    @Test
    fun callCancelledWhileItIsOutIsNotRetried() {
        val call = fixture.service.itemCall()
        fixture.api.onCall = {
            call.cancel()
            status(503)
        }

        assertThrows(IOException::class.java) { call.execute() }

        assertEquals(1, attempts)
        assertEquals(emptyList<Long>(), fixture.pauses)
    }

    @Test
    fun failedRefreshIsNotTakenForAFailureOfTheCall() {
        fixture.api.expireAccessToken()
        listOf(status(503), disconnect()).forEachIndexed { index, answer ->
            fixture.api.onRefresh = { answer }
            fixture.errorOf { item() }

            assertEquals(index + 1, fixture.api.refreshes.size)
            assertEquals(index + 1, attempts)
        }
        assertEquals(emptyList<Long>(), fixture.pauses)
    }

    @Test
    fun retryCarriesTheTokenThatReplacedTheFirstOne() {
        answer(status(503))
        fixture.onPause = {
            fixture.run { fixture.store.replace("R1", ClientFixture.tokens(generation = 2)) }
        }

        fixture.run { fixture.service.item() }

        assertEquals(listOf("Bearer A1", "Bearer A2"), fixture.api.authorizations)
    }

    private fun instant503() = status(503).newBuilder().setHeader("Retry-After", "0").build()
}
