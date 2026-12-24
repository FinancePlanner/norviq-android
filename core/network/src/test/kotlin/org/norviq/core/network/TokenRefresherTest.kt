package org.norviq.core.network

import java.io.IOException
import kotlinx.coroutines.async
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.RuleChain
import org.norviq.core.common.AppEnvironment
import org.norviq.core.model.ApiError
import org.norviq.core.network.ClientFixture.Companion.tokens

/** What the interceptors cannot reach on purpose: the store changing just before a refresh starts. */
class TokenRefresherTest {
    internal val fixture = ClientFixture()

    @get:Rule
    val rules: RuleChain = RuleChain.outerRule(RepeatRule()).around(fixture)

    private val api get() = fixture.api

    @Test
    fun tokensAlreadyReplacedAreNotRefreshedAgain() = fixture.run {
        fixture.store.write(tokens(generation = 2))

        assertEquals(RefreshOutcome.Refreshed(tokens(generation = 2)), fixture.refresher.refresh(tokens()))
        assertEquals(0, api.refreshes.size)
    }

    @Test
    fun endedSessionIsNotRefreshed() = fixture.run {
        fixture.store.write(tokens(generation = 5, sessionId = "session-2"))
        assertEquals(RefreshOutcome.SessionChanged, fixture.refresher.refresh(tokens()))

        fixture.store.clear()
        assertEquals(RefreshOutcome.SessionChanged, fixture.refresher.refresh(tokens()))
        assertEquals(0, api.refreshes.size)
    }

    @Test
    fun refreshGoesToTheIssuerWhateverEnvironmentIsCurrent() = fixture.run {
        fixture.environment = AppEnvironment.PRODUCTION

        assertEquals(RefreshOutcome.Refreshed(tokens(generation = 2)), fixture.refresher.refresh(tokens()))
        assertEquals(1, api.refreshes.size)
        assertEquals(0, fixture.other.refreshes.size)
        assertEquals(tokens(generation = 2), fixture.store.current)
    }

    @Test
    fun refreshThatEndsWhileTheStoreIsReadIsNotRepeated() = fixture.run {
        val gate = Gate()
        api.onRefresh = { request ->
            gate.pass()
            api.rotate(request)
        }
        val first = async { fixture.refresher.refresh(tokens()) }
        gate.awaitArrival()
        // The second caller reads R1, and R1 is spent by the time it can act on it.
        fixture.store.afterRead = {
            gate.open()
            first.await()
        }

        assertEquals(RefreshOutcome.Refreshed(tokens(generation = 2)), fixture.refresher.refresh(tokens()))
        assertEquals(1, api.refreshes.size)
    }

    @Test
    fun storeThatFailsToReadFailsTheCallAsAnApiError() {
        fixture.store.afterRead = { throw IOException("disk") }

        assertEquals(ApiError.Network("disk"), fixture.errorOf { item() })
        assertEquals(0, api.calls.size)
    }

    @Test
    fun storeThatFailsAfterA401FailsTheCallAsAnApiErrorOnce() {
        api.onCall = {
            fixture.store.afterRead = { throw IOException("disk") }
            unauthorized()
        }

        assertTrue(fixture.errorOf { item() } is ApiError.Network)
        assertEquals(1, api.calls.size)
        assertEquals(0, fixture.invalidations)
    }
}
