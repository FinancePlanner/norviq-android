package org.norviq.core.datastore

import androidx.datastore.core.DataStore
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.async
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.joinAll
import kotlinx.coroutines.launch
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.norviq.core.datastore.StoreFixture.Companion.alice
import org.norviq.core.datastore.StoreFixture.Companion.bob
import org.norviq.core.datastore.StoreFixture.Companion.tokens
import org.norviq.core.network.SessionTokens

private const val ROUNDS = 50
private const val CALLERS = 3
private const val FAST_CHANGES = 40_000

class EncryptedTokenStoreRaceTest {
    @get:Rule
    internal val fixture = StoreFixture()
    private val store get() = fixture.store
    private val newerAlice = tokens("alice", 2)

    /** The steps of a change at which another one can come along. Each holds only the first to get there. */
    private val holds =
        listOf<(Gate) -> Unit>(
            { gate -> fixture.cipher.onEncrypt = once(gate) },
            { gate -> fixture.onDisk = once(gate) },
            { gate -> fixture.onWritten = once(gate) }
        )

    private fun once(gate: Gate): () -> Unit {
        val used = AtomicBoolean()
        return { if (used.compareAndSet(false, true)) gate.pass() }
    }

    /**
     * Runs [call] over and over on three threads while [block] runs, and stops when that ends, also by failing. The
     * threads are its own: the callers never pause, and with those of [block] they would leave none on four processors.
     */
    private fun whileCalling(call: suspend () -> Unit, block: suspend CoroutineScope.() -> Unit) =
        Executors.newFixedThreadPool(CALLERS).asCoroutineDispatcher().use { threads ->
            fixture.run {
                val done = AtomicBoolean()
                val callers = List(CALLERS) { launch(threads) { while (!done.get()) call() } }
                try {
                    block()
                } finally {
                    done.set(true)
                }
                callers.joinAll()
            }
        }

    private fun assertSavedToo(expected: SessionTokens?) {
        fixture.restart()
        assertEquals(expected, fixture.run { store.read() })
    }

    @Test
    fun signOutAndSignInDuringAReplaceWin() = repeat(ROUNDS) {
        holds.forEach { hold ->
            fixture.run { store.write(alice) }
            val before = store.generation
            val gate = Gate()
            hold(gate)

            fixture.run {
                val refresh = async { store.replace(alice.refreshToken, newerAlice) }
                gate.awaitArrival()
                // Undispatched: in line behind the refresh by the time this returns.
                val switch =
                    launch(start = CoroutineStart.UNDISPATCHED) {
                        store.clear()
                        store.write(bob)
                    }
                gate.open()

                assertTrue(refresh.await())
                switch.join()
                assertEquals(bob, store.read())
                assertEquals(before + 4, store.generation)
            }
            assertSavedToo(bob)
        }
    }

    @Test
    fun replaceDuringASignOutOrASignInWritesNothing() = repeat(ROUNDS) {
        listOf(null, bob).forEach { next ->
            // Nothing is encrypted to sign out.
            holds.drop(if (next == null) 1 else 0).forEach { hold ->
                fixture.run { store.write(alice) }
                val gate = Gate()
                hold(gate)

                fixture.run {
                    val switch = launch { if (next == null) store.clear() else store.write(next) }
                    gate.awaitArrival()
                    val refresh =
                        async(start = CoroutineStart.UNDISPATCHED) { store.replace(alice.refreshToken, newerAlice) }
                    val end = async(start = CoroutineStart.UNDISPATCHED) { store.clearIf(alice.refreshToken) }
                    gate.open()

                    assertFalse(refresh.await())
                    assertFalse(end.await())
                    switch.join()
                    assertEquals(next, store.read())
                }
                assertSavedToo(next)
            }
        }
    }

    /**
     * Calls are stamped all the while an account signs out and another signs in, with a refresh in between. As in
     * `core/network`, a call may use the tokens it read if its stamp is even and still the current one.
     */
    @Test
    fun callNeverGetsTheTokensOfAnotherSession() {
        val sessions = ConcurrentHashMap<Long, String>()
        // A set, or a slow machine would fill the memory with calls that say the same.
        val calls = ConcurrentHashMap.newKeySet<Pair<Long, String>>()
        val made = AtomicInteger()
        val call = suspend {
            val stamp = store.generation
            val session = store.read()?.sessionId ?: "nobody"
            if (stamp % 2 == 0L && stamp == store.generation) calls += stamp to session
            made.incrementAndGet()
            Unit
        }

        whileCalling(call) {
            repeat(ROUNDS) { round ->
                holds.forEachIndexed { step, hold ->
                    val account = "$round-$step"
                    val gate = Gate()
                    hold(gate)
                    val switch =
                        launch {
                            store.write(tokens(account, 1))
                            sessions[store.generation] = "session-$account"
                            store.replace(tokens(account, 1).refreshToken, tokens(account, 2))
                            store.clear()
                            sessions[store.generation] = "nobody"
                        }
                    gate.awaitArrival()
                    val during = store.generation
                    // Six more calls from three callers: at least one was made from start to end in here.
                    val seen = made.get()
                    while (made.get() < seen + 6) {
                        // Or a caller that failed would leave this waiting for ever.
                        ensureActive()
                        Thread.onSpinWait()
                    }
                    gate.open()
                    switch.join()
                    assertEquals("Odd while an account signs in", 1, during % 2)
                }
            }
        }

        sessions[0] = "nobody"
        calls.forEach { (stamp, session) -> assertEquals("Stamp $stamp", sessions[stamp], session) }
        assertEquals(2L * 2 * ROUNDS * holds.size, store.generation)
    }

    @Suppress("InjectDispatcher")
    private fun storeInMemory(): EncryptedTokenStore {
        val file =
            object : DataStore<ByteArray> {
                private var bytes = ByteArray(0)
                override val data: Flow<ByteArray> = flow { error("The store does not use this") }

                override suspend fun updateData(transform: suspend (t: ByteArray) -> ByteArray) =
                    transform(bytes).also { bytes = it }
            }
        val visits =
            object : SavedVisit {
                private var id: String? = null

                override fun read() = id

                override fun save(id: String) {
                    this.id = id
                }
            }
        return EncryptedTokenStore(file, visits, FakeCipher(), Dispatchers.Unconfined)
    }

    /** The same with nothing held and no disk, so that the callers meet the few instructions between two steps. */
    @Test
    fun evenGenerationNamesOneSession() {
        val store = storeInMemory()
        // The session at generation 0, 2, 4 and 6, and so on.
        val sessions = listOf(null, alice, null, bob)
        val wrong = AtomicInteger()
        fixture.run { store.read() }
        val call = suspend {
            val stamp = store.generation
            val tokens = store.read()
            val current = stamp % 2 == 0L && stamp == store.generation
            if (current && tokens != sessions[(stamp / 2 % 4).toInt()]) wrong.incrementAndGet()
            Unit
        }

        whileCalling(call) {
            repeat(FAST_CHANGES) {
                val next = sessions[(it + 1) % 4]
                if (next == null) store.clear() else store.write(next)
            }
        }

        assertEquals(0, wrong.get())
        assertEquals(2L * FAST_CHANGES, store.generation)
    }

    /** Whoever looks at the visit and then at the state, in the few instructions in which both change. */
    @Test
    fun aVisitIsNeverSeenWithTheSessionBeforeIt() {
        val store = storeInMemory()
        val sessions = ConcurrentHashMap<String, Int>()
        val seen = ConcurrentHashMap.newKeySet<Pair<String, Int>>()
        fixture.run { store.write(tokens("0", 1)) }
        sessions[store.visit.value] = 0
        val call = suspend {
            val visit = store.visit.value
            val state = store.state.value as SessionState.SignedIn
            seen += visit to state.sessionId.removePrefix("session-").toInt()
            Unit
        }

        whileCalling(call) {
            for (next in 1..FAST_CHANGES) {
                store.write(tokens("$next", 1))
                sessions[store.visit.value] = next
            }
        }

        assertEquals("Each has a visit of its own", FAST_CHANGES + 1, sessions.size)
        val tooEarly = seen.filter { (visit, session) -> session < sessions.getValue(visit) }
        assertEquals(emptyList<Pair<String, Int>>(), tooEarly)
    }
}
