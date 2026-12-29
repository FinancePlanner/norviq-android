package org.norviq.core.network

import kotlinx.coroutines.async
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.Response
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.norviq.core.common.AppEnvironment.PRODUCTION
import org.norviq.core.common.AppEnvironment.STAGING

class ResponseEnvironmentTest {
    @get:Rule
    internal val fixture = ClientFixture()
    private val api get() = fixture.api

    @Before
    fun answerEverything() {
        api.onCall = { item() }
        fixture.other.onCall = { item() }
    }

    private suspend fun signIn(): Response = fixture.service.login(Item(1)).raw()

    /** A call with the session's token, if it may carry one. */
    private fun authorized(): Response = fixture.service.itemCall().execute().raw()

    @Test
    fun aResponseHasTheEnvironmentTheCallWasMadeIn() {
        assertEquals(STAGING, fixture.run { signIn() }.environment())

        fixture.environment = PRODUCTION

        assertEquals(PRODUCTION, fixture.run { signIn() }.environment())
        assertEquals(1, fixture.other.calls.size)
    }

    @Test
    fun anotherChoiceWhileTheCallIsUnderWayChangesNothing() {
        val gate = Gate()
        api.onCall = {
            gate.pass()
            item()
        }

        val response =
            fixture.run {
                val answer = async { signIn() }
                gate.awaitArrival()
                fixture.environment = PRODUCTION
                gate.open()
                answer.await()
            }

        assertEquals(STAGING, response.environment())
        assertEquals(1, api.calls.size)
        assertEquals(0, fixture.other.calls.size)
    }

    @Test
    fun theAnswerToAnAuthorizedCallHasIt() {
        assertEquals(STAGING, authorized().environment())
        assertEquals(listOf("Bearer A1"), api.authorizations)
    }

    @Test
    fun theAnswerToACallSentAgainAfterARefreshHasIt() {
        api.expireAccessToken()

        assertEquals(STAGING, authorized().environment())
        assertEquals(listOf("Bearer A1", "Bearer A2"), api.authorizations)
    }

    @Test
    fun aResponseMadeByHandHasNone() {
        val request = Request.Builder().url("https://example.com/").build()
        val response =
            Response.Builder().request(request).protocol(Protocol.HTTP_1_1).code(200).message("OK").build()

        assertNull(response.environment())
    }

    /** Its address is its own, whatever the setting says. */
    @Test
    fun aCallWithAnAddressOfItsOwnHasNone() {
        fixture.environment = PRODUCTION

        fixture.rawCall().execute().use { assertNull(it.environment()) }
        assertEquals(1, api.calls.size)
    }
}
