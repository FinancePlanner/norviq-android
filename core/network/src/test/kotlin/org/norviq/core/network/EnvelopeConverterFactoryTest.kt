package org.norviq.core.network

import mockwebserver3.SocketEffect
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.norviq.core.model.ApiError
import org.norviq.core.model.ApiException

class EnvelopeConverterFactoryTest {
    @get:Rule
    internal val fixture = ClientFixture()

    @Test
    fun bareAndEnvelopeBodiesGiveTheSameValue() {
        listOf("""{"id":7}""", """{"data":{"id":7}}""").forEach { body ->
            fixture.api.onCall = { status(200, body) }
            assertEquals(body, Item(7), fixture.run { fixture.service.item() })
        }
    }

    @Test
    fun requestBodyIsJson() {
        fixture.run { fixture.service.create(Item(3)) }

        val request = fixture.api.calls.single()
        assertEquals("""{"id":3}""", request.body?.utf8())
        assertTrue(request.headers["Content-Type"].orEmpty().startsWith("application/json"))
    }

    @Test
    fun callThatReturnsNothingAcceptsAnyBody() {
        listOf(status(204), status(200), status(200, """{"message":"ok"}""")).forEach { response ->
            fixture.api.onCall = { response }
            fixture.run { fixture.service.delete() }
        }
    }

    @Test
    fun bodyThatDoesNotFitIsADecodingError() {
        val bodies = listOf("", "<html>", "[]", "null", """{"id":"x"}""", """{"other":1}""", """{"data":null}""")
        bodies.forEach { body ->
            fixture.api.onCall = { status(200, body) }
            assertTrue(body, fixture.errorOf { item() } is ApiError.Decoding)
        }
    }

    @Test
    fun emptyAnswerWhereAValueBelongsIsADecodingError() {
        listOf(204, 205).forEach { code ->
            fixture.api.onCall = { status(code) }
            assertTrue("$code", fixture.errorOf { item() } is ApiError.Decoding)
        }
    }

    @Test
    fun decodingErrorDoesNotQuoteTheBody() {
        // What a sign-in answers, with a field of the wrong type.
        fixture.api.onCall = { status(200, """{"id":"x","token":"secret-token"}""") }

        val error = assertThrows(ApiException::class.java) { fixture.run { fixture.service.item() } }
        assertFalse(error.stackTraceToString(), "secret-token" in error.stackTraceToString())
    }

    @Test
    fun bodyThatBreaksOffIsANetworkError() {
        fixture.api.onCall = {
            status(200, """{"id":""")
                .newBuilder()
                .setHeader("Content-Length", "1000")
                .onResponseEnd(SocketEffect.CloseSocket())
                .build()
        }

        assertTrue(fixture.errorOf { item() } is ApiError.Network)
    }
}
