package org.norviq.core.network

import java.io.IOException
import java.lang.reflect.Method
import kotlin.coroutines.Continuation
import okhttp3.Request
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.norviq.core.common.AppEnvironment
import org.norviq.core.model.ApiError
import org.norviq.core.model.ApiException
import org.norviq.core.network.ClientFixture.Companion.NOW
import org.norviq.core.network.ClientFixture.Companion.tokens
import retrofit2.Invocation

class AuthInterceptorTest {
    @get:Rule
    internal val fixture = ClientFixture()
    private val api get() = fixture.api

    private fun signedInUntil(secondsFromNow: Long): SessionTokens =
        tokens(expiresAt = NOW.plusSeconds(secondsFromNow)).also { fixture.run { fixture.store.write(it) } }

    @Test
    fun callCarriesTheAccessToken() {
        fixture.run { fixture.service.item() }

        assertEquals(listOf("Bearer A1"), api.authorizations)
    }

    @Test
    fun callWithAFullUrlOfTheApiCarriesItToo() {
        fixture.run { fixture.service.at("${api.url("/v1/item")}") }

        assertEquals(listOf("Bearer A1"), api.authorizations)
    }

    @Test
    fun noAuthCallCarriesNoTokenAndNeverRefreshes() {
        signedInUntil(5)
        api.onCall = { unauthorized() }

        assertTrue(fixture.errorOf { open() } is ApiError.Unauthorized)
        assertEquals(listOf(null), api.authorizations)
        assertSessionUntouched()
    }

    @Test
    fun signedOutCallGoesOutWithoutAToken() {
        fixture.run { fixture.store.clear() }

        assertTrue(fixture.errorOf { item() } is ApiError.Unauthorized)
        assertEquals(listOf(null), api.authorizations)
        assertEquals(0, api.refreshes.size)
        assertEquals(0, fixture.invalidations)
    }

    @Test
    fun tokensOfAnotherEnvironmentAreNotSentAndStay() {
        fixture.environment = AppEnvironment.PRODUCTION

        assertTrue(fixture.errorOf { item() } is ApiError.Unauthorized)
        assertEquals(listOf(null), fixture.other.authorizations)
        assertEquals(0, fixture.other.refreshes.size)
        assertSessionUntouched()
    }

    @Test
    fun anotherHostGetsNoToken() {
        fixture.other.onCall = { unauthorized() }

        assertTrue(fixture.errorOf { at("${fixture.other.url("/v1/item")}") } is ApiError.Unauthorized)
        assertEquals(listOf(null), fixture.other.authorizations)
        assertSessionUntouched()
    }

    @Test
    fun redirectToAnotherHostGetsNoToken() {
        redirectToOther()
        fixture.other.onCall = { item(2) }

        assertEquals(Item(2), fixture.run { fixture.service.item() })
        assertEquals(listOf("Bearer A1"), api.authorizations)
        assertEquals(listOf(null), fixture.other.authorizations)
    }

    @Test
    fun a401FromTheHostRedirectedToIsNotAboutTheSession() {
        redirectToOther()
        fixture.other.onCall = { unauthorized() }

        assertTrue(fixture.errorOf { item() } is ApiError.Unauthorized)
        assertEquals(listOf(null), fixture.other.authorizations)
        assertSessionUntouched()
    }

    @Test
    fun tokenDroppedByARedirectDoesNotComeBack() {
        redirectToOther()
        fixture.other.onCall = {
            api.onCall = { unauthorized() }
            status(302).newBuilder().setHeader("Location", api.url("/v1/item")).build()
        }

        assertTrue(fixture.errorOf { item() } is ApiError.Unauthorized)
        assertEquals(listOf("Bearer A1", null), api.authorizations)
        assertSessionUntouched()
    }

    @Test
    fun tokenAboutToExpireIsRefreshedFirst() {
        listOf(5L, 10L).forEachIndexed { index, seconds ->
            fixture.run {
                fixture.store.write(checkNotNull(fixture.store.current).copy(accessExpiresAt = inSeconds(seconds)))
            }
            fixture.run { fixture.service.item() }

            assertEquals(index + 1, api.refreshes.size)
            assertEquals("Bearer A${index + 2}", api.authorizations.last())
        }
        assertEquals(2, api.calls.size)
    }

    @Test
    fun tokenWithTimeLeftOrNoKnownExpiryIsNotRefreshed() {
        listOf(inSeconds(11), null).forEach { expiresAt ->
            fixture.run { fixture.store.write(tokens(expiresAt = expiresAt)) }
            fixture.run { fixture.service.item() }
        }

        assertEquals(listOf("Bearer A1", "Bearer A1"), api.authorizations)
        assertEquals(0, api.refreshes.size)
    }

    @Test
    fun failedEarlyRefreshSendsTheCallWithTheCurrentToken() {
        val before = signedInUntil(5)
        val failures =
            listOf(status(400), status(401), status(429), status(503), status(200, "<html>"), disconnect())
        failures.forEachIndexed { index, failure ->
            api.onRefresh = { failure }

            assertEquals(Item(1), fixture.run { fixture.service.item() })
            assertEquals(index + 1, api.refreshes.size)
            assertEquals("Bearer A1", api.authorizations.last())
            assertEquals(before, fixture.store.current)
        }
        assertEquals(0, fixture.invalidations)
    }

    @Test
    fun afterARefusedEarlyRefreshTheCallsOwn401EndsTheSession() {
        signedInUntil(5)
        api.onRefresh = { status(401) }
        api.onCall = { unauthorized() }

        assertTrue(fixture.errorOf { item() } is ApiError.Unauthorized)
        assertEquals(listOf("Bearer A1"), api.authorizations)
        assertNull(fixture.store.current)
        assertEquals(1, fixture.invalidations)
    }

    @Test
    fun expiredTokenIsNotSentWhenTheRefreshFails() {
        val before = signedInUntil(0)

        api.onRefresh = { status(503) }
        assertEquals(503, (fixture.errorOf { item() } as ApiError.Http).status)
        api.onRefresh = { disconnect() }
        assertTrue(fixture.errorOf { item() } is ApiError.Network)
        api.onRefresh = { status(200, "<html>") }
        assertTrue(fixture.errorOf { item() } is ApiError.Decoding)

        assertEquals(3, api.refreshes.size)
        assertEquals(0, api.calls.size)
        assertEquals(before, fixture.store.current)
        assertEquals(0, fixture.invalidations)
    }

    @Test
    fun failedRefreshKeepsItsCause() {
        // Before the call goes out, and after its 401.
        listOf(0L, 900L).forEach { secondsLeft ->
            signedInUntil(secondsLeft)
            api.onCall = { unauthorized() }
            api.onRefresh = { disconnect() }

            val failure = assertThrows(ApiException::class.java) { fixture.service.itemCall().execute() }

            assertTrue("${failure.error}", failure.error is ApiError.Network)
            assertTrue("$secondsLeft: ${failure.cause}", failure.cause is IOException)
        }
    }

    @Test
    fun expiredTokenWithARefusedRefreshEndsTheSession() {
        signedInUntil(-60)
        api.onRefresh = { status(401) }

        assertTrue(fixture.errorOf { item() } is ApiError.Unauthorized)
        assertEquals(0, api.calls.size)
        assertNull(fixture.store.current)
        assertEquals(1, fixture.invalidations)
    }

    @Test
    fun tokenThatExpiresWhileTheRefreshFailsIsNotSent() {
        signedInUntil(5)
        api.onRefresh = {
            fixture.time = NOW.plusSeconds(6)
            status(503)
        }

        assertEquals(503, (fixture.errorOf { item() } as ApiError.Http).status)
        assertEquals(0, api.calls.size)
    }

    @Test
    fun environmentSwitchedDuringAnEarlyRefreshStopsTheCall() {
        signedInUntil(5)
        api.onRefresh = { request ->
            fixture.environment = AppEnvironment.PRODUCTION
            api.rotate(request)
        }

        assertTrue(fixture.errorOf { item() } is ApiError.Unauthorized)
        assertEquals(0, api.calls.size + fixture.other.calls.size)
        assertEquals("R2", fixture.store.current?.refreshToken)
    }

    @Test
    fun requestThatSkipsTheCallFactoryFailsAndNamesIt() {
        val noAuth = checkNotNull(TestApi::class.java.getMethod("open", Continuation::class.java))
        val requests =
            listOf(
                Request.Builder().url(api.url("/v1/item")),
                Request.Builder().url(api.url("/v1/item")).tag(Invocation::class.java, invocationOf(noAuth)),
                Request.Builder().url(fixture.other.url("/v1/item")),
                Request.Builder().url(fixture.retrofit.baseUrl())
            ).map { it.build() }

        listOf(tokens(), null).forEach { session ->
            fixture.run { if (session == null) fixture.store.clear() else fixture.store.write(session) }
            requests.forEach { request ->
                val failure = assertThrows(ApiException::class.java) { fixture.client.newCall(request).execute() }

                assertTrue("${request.url}: ${failure.error}", failure.error is ApiError.Network)
                assertTrue(failure.message, "EnvironmentCallFactory" in failure.error.message)
            }
        }
        assertEquals(0, api.calls.size + fixture.other.calls.size)
    }

    private fun invocationOf(method: Method) =
        Invocation.of(TestApi::class.java, fixture.service, method, listOf<Any>())

    @Test
    fun requestToAnotherHostNeedsNoCallFactory() {
        val images = FakeApi().also { it.start() }
        images.onCall = { item() }

        fixture.client.newCall(Request.Builder().url(images.url("/logo.png")).build()).execute().close()
        images.stop()

        assertEquals(listOf(null), images.authorizations)
    }

    private fun inSeconds(seconds: Long) = NOW.plusSeconds(seconds)

    private fun redirectToOther() {
        api.onCall = {
            status(302).newBuilder().setHeader("Location", fixture.other.url("/v1/item")).build()
        }
    }

    private fun assertSessionUntouched() {
        assertEquals("A1", fixture.store.current?.accessToken)
        assertEquals("R1", fixture.store.current?.refreshToken)
        assertEquals(0, api.refreshes.size)
        assertEquals(0, fixture.invalidations)
    }
}
