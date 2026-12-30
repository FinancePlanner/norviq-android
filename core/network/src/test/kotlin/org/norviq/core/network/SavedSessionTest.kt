package org.norviq.core.network

import java.security.GeneralSecurityException
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import kotlinx.coroutines.async
import kotlinx.coroutines.launch
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.RuleChain
import org.junit.rules.Timeout
import org.norviq.core.datastore.UnreadableValueException
import org.norviq.core.model.ApiError
import org.norviq.core.model.ApiException
import org.norviq.core.network.ClientFixture.Companion.NOW
import org.norviq.core.network.ClientFixture.Companion.tokens

/** What only the app's own store does: it has to load the session first, and its cipher can fail. */
class SavedSessionTest {
    internal val fixture = ClientFixture(StoreKind.ENCRYPTED)

    @get:Rule
    val rules: RuleChain = RuleChain.outerRule(Timeout(2, TimeUnit.MINUTES)).around(fixture)

    private val api get() = fixture.api
    private val otherAccount = SessionTokens("B1", "S1", NOW.plusSeconds(900), "session-2", tokens().environment)

    @Test
    fun callMadeBeforeTheStoreHasLoadedBelongsToTheSavedSession() = fixture.run {
        val gate = Gate()
        fixture.cipher.onDecrypt = gate::pass
        val call = fixture.rawCall()
        assertEquals(0, fixture.store.generation)

        val answer = async(fixture.dispatchers.io) { call.execute().use { it.code } }
        gate.awaitArrival()
        assertEquals(0, api.calls.size)
        gate.open()

        assertEquals(200, answer.await())
        assertEquals(listOf("Bearer A1"), api.authorizations)
    }

    @Test
    fun callMadeBeforeTheStoreHasLoadedIsNotSentAsTheNextAccount() = fixture.run {
        val call = fixture.rawCall()
        fixture.store.write(otherAccount)

        val failure = assertThrows(ApiException::class.java) { call.execute() }

        assertTrue("${failure.error}", failure.error is ApiError.Unauthorized)
        assertEquals(0, api.calls.size)
    }

    @Test
    fun passingCipherFaultFailsTheCallAndKeepsTheSession() {
        fixture.cipher.onDecrypt = { throw GeneralSecurityException("busy") }
        assertEquals(ApiError.Network("Could not read or update the session"), fixture.errorOf { item() })
        assertEquals(0, api.calls.size)

        fixture.cipher.onDecrypt = {}
        assertEquals(Item(1), fixture.run { fixture.service.item() })
        assertEquals(listOf("Bearer A1"), api.authorizations)
        assertEquals(0, fixture.invalidations)
    }

    @Test
    fun lostSessionIsSignedOutAndNotAnErrorOnEveryLaunch() {
        fixture.cipher.onDecrypt = { throw UnreadableValueException() }

        assertTrue(fixture.errorOf { item() } is ApiError.Unauthorized)

        assertEquals(listOf(null), api.authorizations)
        assertNull(fixture.store.current)
        assertEquals(0, fixture.store.generation)
    }

    @Test
    fun refreshedTokensThatCouldNotBeSealedAreSavedLater() {
        api.expireAccessToken()
        fixture.cipher.onEncrypt = { throw GeneralSecurityException("busy") }
        assertEquals(ApiError.Network("Could not read or update the session"), fixture.errorOf { item() })
        assertEquals(tokens(), fixture.store.current)

        fixture.cipher.onEncrypt = {}
        assertEquals(Item(1), fixture.run { fixture.service.item() })
        assertEquals(1, api.refreshes.size)
        assertEquals(tokens(generation = 2), fixture.store.current)
    }

    @Test
    fun sessionKeepsItsUserNameWhenACallRefreshesIt() {
        fixture.run { fixture.store.write(tokens().copy(username = "valid_user")) }
        api.expireAccessToken()

        assertEquals(Item(1), fixture.run { fixture.service.item() })

        assertEquals(tokens(generation = 2).copy(username = "valid_user"), fixture.store.current)
    }

    /** As in the app. A test of a caller that must not be cut off means nothing if the store cannot be. */
    @Test
    fun aSignInThatIsCancelledBeforeItIsWrittenHasNotHappened() = fixture.run {
        fixture.store.read()
        val sealing = Gate()
        fixture.cipher.onEncrypt = sealing::pass
        val signIn = launch { fixture.store.write(otherAccount) }
        sealing.awaitArrival()

        signIn.cancel()
        sealing.open()
        signIn.join()

        assertEquals(tokens(), fixture.store.current)
    }

    @Test
    fun callsMadeAroundAnAccountSwitchNeverCrossOver() = repeat(50) {
        fixture.run {
            api.onCall = { item() }
            fixture.store.write(tokens())
            val sent = api.calls.size
            val gate = Gate()
            val held = AtomicBoolean()
            fixture.cipher.onEncrypt = { if (held.compareAndSet(false, true)) gate.pass() }

            val before = fixture.rawCall()
            val switch =
                launch {
                    fixture.store.clear()
                    fixture.store.write(otherAccount)
                }
            gate.awaitArrival()
            val during = fixture.rawCall()
            gate.open()
            switch.join()
            val after = fixture.rawCall()

            listOf(before, during).forEach {
                val failure = assertThrows(ApiException::class.java) { it.execute() }
                assertTrue("${failure.error}", failure.error is ApiError.Unauthorized)
            }
            assertEquals(200, after.execute().use { it.code })
            assertEquals(listOf("Bearer B1"), api.authorizations.drop(sent))
        }
    }
}
