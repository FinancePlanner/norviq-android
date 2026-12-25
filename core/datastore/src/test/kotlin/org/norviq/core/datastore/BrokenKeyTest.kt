package org.norviq.core.datastore

import java.io.IOException
import java.security.ProviderException
import java.security.UnrecoverableKeyException
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.norviq.core.datastore.StoreFixture.Companion.alice
import org.norviq.core.datastore.StoreFixture.Companion.bob
import org.norviq.core.datastore.StoreFixture.Companion.tokens
import org.norviq.core.network.SessionTokens
import org.robolectric.RobolectricTestRunner

/** The store with the real cipher, whose key breaks in ways that nobody can tell from a passing fault. */
@RunWith(RobolectricTestRunner::class)
class BrokenKeyTest {
    @get:Rule
    internal val fixture = StoreFixture()
    private val store get() = fixture.store
    private val keys = FakeKeys()
    private val newerAlice = tokens("alice", 2)
    private val unclear =
        UnrecoverableKeyException("Failed to obtain information about key").apply { initCause(ProviderException()) }

    @Before
    fun useTheRealCipher() = restart()

    private fun restart() = fixture.restart(with = KeystoreCipher(keys))

    private fun read(): SessionTokens? = fixture.run { store.read() }

    private fun assertSaved(expected: SessionTokens?) {
        assertEquals(expected, read())
        restart()
        assertEquals(expected, read())
    }

    @Test
    fun signingOutIsAlwaysAWayBackIn() {
        fixture.run { store.write(alice) }
        restart()
        keys.failure = unclear
        repeat(2) {
            assertThrows(UnrecoverableKeyException::class.java) { read() }
            restart()
        }

        fixture.run { store.clear() }
        assertNull(read())
        fixture.run { store.write(bob) }

        assertSaved(bob)
    }

    @Test
    fun signInAfterARestartOnAnEmptyFileNeedsNoOldKey() {
        fixture.run { store.write(alice) }
        fixture.run { store.clear() }
        keys.failure = unclear
        listOf(true, false).forEach { readFirst ->
            restart()
            if (readFirst) assertNull(read())

            fixture.run { store.write(bob) }

            assertSaved(bob)
            fixture.run { store.clear() }
            keys.failure = unclear
        }
    }

    @Test
    fun keyStaysAsLongAsASessionIsSaved() {
        fixture.run { store.write(alice) }
        fixture.run { store.replace(alice.refreshToken, newerAlice) }
        restart()
        fixture.run { store.replace(newerAlice.refreshToken, alice) }
        assertEquals("A refresh uses the key there is", 1, keys.created)

        restart()
        keys.failure = unclear
        assertThrows(Exception::class.java) { fixture.run { store.write(bob) } }
        assertEquals(1, keys.created)

        keys.failure = null
        assertSaved(alice)
    }

    /** DataStore's own memory says the file is empty by then. */
    @Test
    fun keyStaysIfTheSignOutNeverReachedTheFile() {
        fixture.run { store.write(alice) }
        lateinit var block: StoreFixture.Block
        fixture.onDisk = { block = fixture.blockFile() }
        assertThrows(IOException::class.java) { fixture.run { store.clear() } }
        block.undo()

        fixture.onDisk = { throw IOException("disk full") }
        assertThrows(IOException::class.java) { fixture.run { store.write(bob) } }

        assertEquals(1, keys.created)
        fixture.onDisk = {}
        assertSaved(alice)
    }

    @Test
    fun signOutNeedsNoKeystore() {
        fixture.run { store.write(alice) }
        keys.failure = unclear
        keys.creationFailure = ProviderException("No new ones either")

        fixture.run { store.clear() }

        assertSaved(null)
    }

    @Test
    fun signInThatFailedHalfWayWorksTheNextTime() {
        val steps =
            mapOf<String, Pair<() -> Unit, () -> Unit>>(
                "making the key" to
                    Pair({ keys.creationFailure = ProviderException("busy") }, { keys.creationFailure = null }),
                "writing" to Pair({ fixture.onDisk = { throw IOException("disk full") } }, { fixture.onDisk = {} })
            )
        steps.forEach { (step, fault) ->
            val (fail, repair) = fault
            listOf(null, unclear).forEach { broken ->
                fixture.run { store.clear() }
                restart()
                keys.failure = broken
                fail()

                repeat(2) { assertThrows(step, Exception::class.java) { fixture.run { store.write(bob) } } }
                assertNull(step, read())
                assertEquals("$step: generation", 0, store.generation % 2)
                repair()

                fixture.run { store.write(bob) }
                assertSaved(bob)
            }
        }
    }
}
