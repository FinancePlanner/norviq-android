package org.norviq.core.network

import java.io.IOException
import mockwebserver3.MockResponse
import okhttp3.Request
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.norviq.core.model.ApiError
import org.norviq.core.model.ApiException
import org.norviq.core.network.ClientFixture.Companion.NOW
import org.norviq.core.network.ClientFixture.Companion.tokens

/**
 * The session code failing in ways the network does not. Anything but an IOException would end the app on
 * OkHttp's thread, and a message can quote what it failed on, tokens included.
 */
class StoreFailureTest {
    @get:Rule
    internal val fixture = ClientFixture()
    private val api get() = fixture.api
    private val failures = listOf(IOException("bad secret-token"), IllegalStateException("bad secret-token"))

    @Test
    fun unreadableStoreFailsTheCallAsAnApiError() = failures.forEach { failure ->
        fixture.store.beforeRead = { throw failure }

        assertSafe(fixture.failureOf { item() })
        assertEquals(0, api.calls.size)
    }

    @Test
    fun unreadableStoreAfterA401FailsTheCallAsAnApiErrorOnce() = failures.forEachIndexed { index, failure ->
        fixture.store.beforeRead = {}
        api.onCall = {
            fixture.store.beforeRead = { throw failure }
            unauthorized()
        }

        assertSafe(fixture.failureOf { item() })
        assertEquals(index + 1, api.calls.size)
        assertEquals(0, fixture.invalidations)
    }

    @Test
    fun unreadableStoreDuringAnEarlyRefreshDoesNotStopTheCall() = failures.forEachIndexed { index, failure ->
        fixture.store.beforeRead = {}
        fixture.run { fixture.store.write(tokens(expiresAt = NOW.plusSeconds(5))) }
        fixture.store.afterRead = { fixture.store.beforeRead = { throw failure } }

        assertEquals(Item(1), fixture.run { fixture.service.item() })
        assertEquals(List(index + 1) { "Bearer A1" }, api.authorizations)
        assertEquals(0, api.refreshes.size)
    }

    @Test
    fun unreadableStoreFailsACallWhoseTokenHasExpired() = failures.forEach { failure ->
        fixture.store.beforeRead = {}
        fixture.run { fixture.store.write(tokens(expiresAt = NOW)) }
        fixture.store.afterRead = { fixture.store.beforeRead = { throw failure } }

        assertSafe(fixture.failureOf { item() })
        assertEquals(0, api.calls.size)
    }

    @Test
    fun earlyRefreshThatCannotBeSavedDoesNotStopTheCall() = failures.forEach { failure ->
        fixture.run { fixture.store.write(tokens(expiresAt = NOW.plusSeconds(5))) }
        fixture.store.beforeReplace = { throw failure }
        api.onCall = { item() }

        assertEquals(Item(1), fixture.run { fixture.service.item() })
        assertEquals("Bearer A1", api.authorizations.last())
        assertEquals(1, api.refreshes.size)
    }

    @Test
    fun refreshThatCannotBeSavedFailsTheCallAndKeepsTheSession() {
        api.expireAccessToken()
        failures.forEach { failure ->
            fixture.store.beforeReplace = { throw failure }
            assertSafe(fixture.failureOf { item() })
        }
        fixture.store.beforeReplace = {}

        assertEquals(Item(1), fixture.run { fixture.service.item() })
        assertEquals(1, api.refreshes.size)
        assertEquals(tokens(generation = 2), fixture.store.current)
        assertEquals(0, fixture.invalidations)
    }

    @Test
    fun sessionThatCannotBeClearedIsEndedByTheNextCall() {
        api.onCall = { unauthorized() }
        api.onRefresh = { status(401) }
        failures.forEach { failure ->
            fixture.store.beforeClearIf = { throw failure }

            assertSafe(fixture.failureOf { item() })
            assertEquals(tokens(), fixture.store.current)
            assertEquals(0, fixture.invalidations)
        }
        fixture.store.beforeClearIf = {}

        assertTrue(fixture.errorOf { item() } is ApiError.Unauthorized)
        assertNull(fixture.store.current)
        assertEquals(1, fixture.invalidations)
    }

    @Test
    fun storedTokenThatDoesNotFitAHeaderFailsTheCall() {
        fixture.run { fixture.store.write(tokens().copy(accessToken = "secret-token\n")) }

        assertSafe(fixture.failureOf { item() })
        assertEquals(0, api.calls.size)
    }

    @Test
    fun failureWhileTheRefreshReplyIsReadReachesTheCaller() {
        api.expireAccessToken()
        api.onRefresh = { request ->
            fixture.onClock = { error("bad secret-token") }
            api.rotate(request)
        }

        assertSafe(fixture.failureOf { item() })
        assertEquals(0, fixture.invalidations)
    }

    @Test
    fun errorsAreNotHidden() {
        val call = fixture.client.newCall(Request.Builder().url(api.url("/v1/item")).build())
        assertThrows(StackOverflowError::class.java) { blocking(call) { throw StackOverflowError() } }

        fixture.store.beforeReplace = { throw StackOverflowError() }
        assertThrows(StackOverflowError::class.java) { fixture.run { fixture.refresher.refresh(tokens()) } }
    }

    /** The error itself says no more than that something failed. */
    @Test
    fun theSanitisedCauseIsLoggedOnce() = failures.forEachIndexed { index, failure ->
        fixture.store.beforeRead = { throw failure }

        assertSafe(fixture.failureOf { item() })

        assertEquals(index + 1, fixture.loggedFailures.size)
        val logged = fixture.loggedFailures.last()
        assertEquals(failure.javaClass.name, logged.message)
        assertEquals(failure.stackTrace.toList(), logged.stackTrace.toList())
        assertNull(logged.cause)
    }

    @Test
    fun aFailureAfterA401IsLoggedToo() {
        api.onCall = {
            fixture.store.beforeRead = { error("bad secret-token") }
            unauthorized()
        }

        assertSafe(fixture.failureOf { item() })

        assertEquals(listOf(IllegalStateException::class.java.name), fixture.loggedFailures.map { it.message })
    }

    @Test
    fun whatIsNoFailureOfTheSessionIsNotLogged() {
        api.onCall = { MockResponse(code = 404) }
        fixture.failureOf { item() }
        fixture.run { fixture.store.clear() }
        api.onCall = { unauthorized() }
        fixture.failureOf { item() }

        assertEquals(emptyList<Throwable>(), fixture.loggedFailures)
    }

    /** An [ApiError] with a fixed text, and nothing of the original message in it or its causes. */
    private fun assertSafe(failure: ApiException) {
        assertEquals(ApiError.Network("Could not read or update the session"), failure.error)
        generateSequence<Throwable>(failure) { it.cause }.forEach {
            assertFalse("$it", "secret-token" in "$it")
        }
    }
}
