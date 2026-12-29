package org.norviq.core.network

import java.io.IOException
import kotlinx.coroutines.async
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.RuleChain
import org.norviq.core.common.AppEnvironment
import org.norviq.core.network.ClientFixture.Companion.NOW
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
    fun refreshKeepsWhoTheSessionBelongsTo() = fixture.run {
        val named = tokens().copy(username = "valid_user")
        fixture.store.write(named)

        val new = tokens(generation = 2).copy(username = "valid_user")
        assertEquals(RefreshOutcome.Refreshed(new), fixture.refresher.refresh(named))

        val stored = fixture.store.read()
        assertEquals("valid_user", stored?.username)
        assertEquals(named.sessionId, stored?.sessionId)
        assertEquals(named.environment, stored?.environment)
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
    fun tokensTheStoreCouldNotSaveAreSavedLater() = fixture.run {
        listOf(IOException("disk"), IllegalStateException("keystore")).forEachIndexed { index, failure ->
            val spent = tokens(generation = index + 1)
            fixture.store.beforeReplace = { throw failure }
            // The second time there is no refresh to send: the server would refuse the spent token.
            repeat(2) {
                assertTrue(fixture.refresher.refresh(spent) is RefreshOutcome.Failed)
                assertEquals(spent, fixture.store.current)
                assertEquals(index + 1, api.refreshes.size)
            }
            fixture.store.beforeReplace = {}

            val new = tokens(generation = index + 2)
            assertEquals(RefreshOutcome.Refreshed(new), fixture.refresher.refresh(spent))
            assertEquals(new, fixture.store.current)
            assertEquals(index + 1, api.refreshes.size)
        }
    }

    @Test
    fun tokensSavedLateAreRefreshedIfTheyHaveExpired() = fixture.run {
        failToSaveOnce()
        fixture.time = NOW.plusSeconds(1_000)

        val new = tokens(generation = 3, expiresAt = NOW.plusSeconds(1_900))
        assertEquals(RefreshOutcome.Refreshed(new), fixture.refresher.refresh(tokens()))
        assertEquals(new, fixture.store.current)
        assertEquals(2, api.refreshes.size)
    }

    @Test
    fun unsavedTokensAreDroppedWhenTheirSessionIsOver() = fixture.run {
        failToSaveOnce()
        fixture.store.beforeReplace = { fixture.store.clear() }
        assertEquals(RefreshOutcome.SessionChanged, fixture.refresher.refresh(tokens()))
        assertNull(fixture.store.current)
        fixture.store.beforeReplace = {}

        // With nothing kept from the old session, the token in the store is sent, whatever comes of it.
        fixture.store.write(tokens())
        assertTrue(fixture.refresher.refresh(tokens()) is RefreshOutcome.Rejected)
        assertEquals(2, api.refreshes.size)
    }

    @Test
    fun unsavedTokensNeverReachAnotherAccount() = fixture.run {
        failToSaveOnce()
        val other = SessionTokens("B1", "S1", NOW, "session-2", tokens().environment)
        fixture.store.write(other)
        api.onRefresh = { tokensResponse("B2", "S2") }

        val new = other.copy(accessToken = "B2", refreshToken = "S2", accessExpiresAt = NOW.plusSeconds(900))
        assertEquals(RefreshOutcome.Refreshed(new), fixture.refresher.refresh(other))
        assertEquals(new, fixture.store.current)
        assertEquals("""{"refreshToken":"S1"}""", api.refreshes.last().body?.utf8())

        // Nor do they stay in memory: with the first session back, its stored token is sent.
        fixture.store.write(tokens())
        fixture.refresher.refresh(tokens())
        assertEquals("""{"refreshToken":"R1"}""", api.refreshes.last().body?.utf8())
    }

    private suspend fun failToSaveOnce() {
        fixture.store.beforeReplace = { throw IOException("disk") }
        assertTrue(fixture.refresher.refresh(tokens()) is RefreshOutcome.Failed)
        fixture.store.beforeReplace = {}
    }
}
