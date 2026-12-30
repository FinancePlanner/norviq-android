package org.norviq.core.datastore

import java.io.File
import java.io.IOException
import java.security.GeneralSecurityException
import java.security.KeyException
import java.security.ProviderException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.cancel
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.yield
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.norviq.core.common.AppEnvironment
import org.norviq.core.datastore.StoreFixture.Companion.alice
import org.norviq.core.datastore.StoreFixture.Companion.bob
import org.norviq.core.datastore.StoreFixture.Companion.tokens
import org.norviq.core.network.SessionTokens

class EncryptedTokenStoreTest {
    @get:Rule
    internal val fixture = StoreFixture()
    private val store get() = fixture.store
    private val newerAlice = tokens("alice", 2)
    private val aliceIsIn = SessionState.SignedIn("session-alice")

    /** Every change to a store that holds [alice], and what it should leave behind. */
    private class Change(
        val name: String,
        val result: SessionTokens?,
        val movesGeneration: Boolean,
        val block: suspend EncryptedTokenStore.() -> Unit
    )

    private val changes =
        listOf(
            Change("write", bob, true) { write(bob) },
            Change("clear", null, true) { clear() },
            Change("clearIf", null, true) { assertTrue(clearIf(alice.refreshToken)) },
            Change("replace", newerAlice, false) { assertTrue(replace(alice.refreshToken, newerAlice)) }
        )

    /** Runs [test] for each change, on a store in a new process that finds [alice] saved. */
    private fun forEachChange(loaded: Boolean = true, test: (Change) -> Unit) = changes.forEach {
        fixture.run { store.write(alice) }
        fixture.restart()
        if (loaded) fixture.run { store.read() }
        test(it)
    }

    private fun read(): SessionTokens? = fixture.run { store.read() }

    private fun assertHolds(name: String, expected: SessionTokens?) {
        assertEquals(name, expected, read())
        assertEquals("$name: generation", 0, store.generation % 2)
        assertEquals("$name: state", stateOf(expected), store.state.value)
        fixture.restart()
        assertEquals("$name, saved", expected, read())
    }

    private fun stateOf(tokens: SessionTokens?) =
        tokens?.let { SessionState.SignedIn(it.sessionId) } ?: SessionState.SignedOut

    @Test
    fun savedSessionSurvivesTheProcess() {
        listOf(alice, alice.copy(accessExpiresAt = null, environment = AppEnvironment.LOCAL)).forEach { session ->
            fixture.run { store.write(session) }
            assertEquals(session, read())

            fixture.restart()

            assertEquals(session, read())
            assertEquals("Loading starts no session", 0, store.generation)
        }
    }

    @Test
    fun theUserNameIsSavedWithTheSession() {
        fixture.run { store.write(alice.copy(username = "valid_user")) }
        fixture.restart()
        assertEquals(alice.copy(username = "valid_user"), read())

        fixture.run { store.replace(alice.refreshToken, newerAlice.copy(username = "valid_user")) }
        fixture.restart()
        assertEquals(newerAlice.copy(username = "valid_user"), read())
        assertFalse("valid_user" in fixture.file.readBytes().toString(Charsets.ISO_8859_1))
    }

    /** The first version of the app wrote no name. */
    @Test
    fun aSessionSavedWithoutAUserNameKeepsEverythingElse() {
        val saved =
            """{"accessToken":"${alice.accessToken}","refreshToken":"${alice.refreshToken}",""" +
                """"accessExpiresAt":"${alice.accessExpiresAt}","sessionId":"${alice.sessionId}",""" +
                """"environment":"STAGING"}"""
        fixture.run { store.write(bob.copy(username = "valid_user")) }
        fixture.restart()
        fixture.file.writeBytes(fixture.cipher.encrypt(saved.encodeToByteArray(), false))

        val session = read()

        assertEquals(alice, session)
        assertEquals("", session?.username)
    }

    @Test
    fun nobodyIsSignedInAtFirst() {
        assertNull(read())
        assertEquals(SessionState.SignedOut, store.state.value)
        assertFalse(fixture.run { store.replace("", alice) || store.clearIf("") })
        assertEquals(0, store.generation)
    }

    @Test
    fun fileShowsNothingOfTheSession() {
        fixture.run { store.write(alice) }

        val bytes = fixture.file.readBytes().toString(Charsets.ISO_8859_1)
        listOf(alice.accessToken, alice.refreshToken, alice.sessionId, "oken").forEach { assertFalse(it, it in bytes) }
        assertEquals(
            "Nothing else is left behind",
            setOf(fixture.file, fixture.visitFile),
            fixture.file.parentFile?.listFiles()?.toSet()
        )
        assertEquals("The visit is no part of the session", store.visit.value, fixture.visitFile.readText())
    }

    @Test
    fun savedFormPrintsNoTokens() {
        val type = Class.forName("org.norviq.core.datastore.SavedSession")
        val constructor = type.declaredConstructors.first { it.parameterCount == 6 }.apply { isAccessible = true }

        val text = constructor.newInstance("secret-a", "secret-r", null, "session", "STAGING", "secret-name").toString()

        assertFalse(text, "secret" in text)
    }

    @Test
    fun signOutEmptiesTheFile() {
        fixture.run { store.write(alice) }
        fixture.run { store.clear() }

        assertEquals(0, fixture.file.length())
        assertHolds("clear", null)
    }

    @Test
    fun sessionIsDecryptedOnce() {
        fixture.run { store.write(alice) }
        fixture.restart()
        fixture.run { List(10) { async { store.read() } }.awaitAll() }.forEach { assertEquals(alice, it) }

        fixture.run { store.replace(alice.refreshToken, newerAlice) }
        fixture.run { store.replace(newerAlice.refreshToken, alice) }

        assertEquals(alice, read())
        assertEquals(1, fixture.cipher.decryptions.get())
    }

    @Test
    fun replaceAndClearIfLeaveAnotherSessionAlone() {
        listOf(bob, null).forEach { other ->
            fixture.run { if (other == null) store.clear() else store.write(other) }
            val before = store.generation

            assertFalse(fixture.run { store.replace(alice.refreshToken, newerAlice) })
            assertFalse(fixture.run { store.clearIf(alice.refreshToken) })

            assertEquals(before, store.generation)
            assertHolds("other", other)
        }
    }

    // Permanent and passing failures

    private fun List<String>.lost() = map { it.removePrefix("Lost session dropped: ") }

    @Test
    fun lostSessionMeansSignedOut() {
        val losses =
            mapOf<String, (FakeCipher) -> Unit>(
                "sealed for good" to { it.onDecrypt = { throw UnreadableValueException() } },
                // The class of the cause says more. Its message could say too much.
                "key gone" to { it.onDecrypt = { throw UnreadableValueException(KeyException("access-alice-1")) } },
                "not JSON" to { fixture.file.writeBytes(it.encrypt("access-alice-1".encodeToByteArray(), false)) },
                "field missing" to
                    { fixture.file.writeBytes(it.encrypt("""{"accessToken":"a"}""".encodeToByteArray(), false)) },
                "bad date" to { change(it, alice.accessExpiresAt.toString(), "soon") },
                "unknown environment" to { change(it, "STAGING", "MOON") }
            )
        val logged =
            mapOf(
                "sealed for good" to UnreadableValueException::class.java.name,
                "key gone" to KeyException::class.java.name
            )
        losses.forEach { (name, lose) ->
            fixture.run { store.write(alice) }
            fixture.restart()
            lose(fixture.cipher)

            fixture.log.clear()
            assertNull(name, read())
            assertEquals(name, listOf(logged.getOrDefault(name, "no session in it")), fixture.log.lost())
            assertEquals("$name: loading starts no session", 0, store.generation)
            assertEquals(name, SessionState.SignedOut, store.state.value)
            assertEquals("$name: the file", 0, fixture.file.length())

            fixture.run { store.write(bob) }
            assertHolds(name, bob)
        }
    }

    private fun change(cipher: FakeCipher, old: String, new: String) {
        val plain = cipher.decrypt(fixture.file.readBytes()).decodeToString()
        assertTrue(plain, old in plain)
        fixture.file.writeBytes(cipher.encrypt(plain.replace(old, new).encodeToByteArray(), false))
    }

    @Test
    fun lostSessionThatCannotBeDeletedIsSignedOutToo() {
        fixture.run { store.write(alice) }
        fixture.restart()
        fixture.cipher.onDecrypt = { throw UnreadableValueException() }
        fixture.onDisk = { throw IOException("disk full") }

        assertNull(read())
        assertEquals(SessionState.SignedOut, store.state.value)
    }

    @Test
    fun passingFaultKeepsTheSessionForTheNextRead() {
        listOf(GeneralSecurityException("busy"), ProviderException("busy"), IllegalStateException("busy")).forEach {
            fixture.run { store.write(alice) }
            fixture.restart()
            val saved = fixture.file.readBytes()
            fixture.cipher.onDecrypt = { throw it }

            repeat(2) { _ -> assertThrows(it.javaClass) { read() } }
            assertThrows(it.javaClass) { fixture.run { store.replace(alice.refreshToken, newerAlice) } }
            assertThrows(it.javaClass) { fixture.run { store.clearIf(alice.refreshToken) } }

            assertArrayEquals(saved, fixture.file.readBytes())
            assertEquals(0, store.generation)
            assertEquals(SessionState.Unknown, store.state.value)

            fixture.cipher.onDecrypt = {}
            assertEquals(alice, read())
            assertEquals(aliceIsIn, store.state.value)
        }
    }

    @Test
    fun fileThatCannotBeReadKeepsTheSessionForTheNextRead() {
        fixture.run { store.write(alice) }
        fixture.restart()
        val block = fixture.blockFile()

        assertThrows(IOException::class.java) { read() }
        assertEquals(SessionState.Unknown, store.state.value)

        block.undo()
        assertEquals(alice, read())
    }

    @Test
    fun signInAndSignOutWorkWhileTheOldSessionCannotBeRead() {
        listOf(bob, null).forEach { next ->
            fixture.run { store.write(alice) }
            fixture.restart()
            fixture.cipher.onDecrypt = { throw GeneralSecurityException("busy") }

            fixture.run { if (next == null) store.clear() else store.write(next) }

            assertHolds("next", next)
        }
    }

    /** `SessionStarter.start` counts on this: nobody is found signed in, whatever is wrong with the storage by then. */
    @Test
    fun afterTheEndOfASessionAReadNeedsNeitherTheFileNorTheCipher() {
        val lose = {
            fixture.restart()
            fixture.cipher.onDecrypt = { throw UnreadableValueException() }
        }
        val ends =
            mapOf<String, () -> Unit>(
                "sign-out" to { fixture.run { store.clear() } },
                "lost session" to {
                    lose()
                    assertNull(read())
                },
                "lost session that stays in the file" to {
                    lose()
                    fixture.onDisk = { throw IOException("disk full") }
                    assertNull(read())
                    assertTrue(fixture.file.length() > 0)
                }
            )
        ends.forEach { (name, end) ->
            fixture.restart()
            fixture.run { store.write(alice) }
            end()
            fixture.cipher.onDecrypt = ::refuseTheCipher
            fixture.cipher.onEncrypt = ::refuseTheCipher
            val block = fixture.blockFile()

            assertNull(name, read())

            block.undo()
        }
    }

    private fun refuseTheCipher(): Unit = throw AssertionError("The cipher was asked")

    // A change that fails or is cancelled

    @Test
    fun failedChangeChangesNothing() {
        val steps =
            mapOf<String, () -> () -> Unit>(
                "encrypting" to {
                    fixture.cipher.onEncrypt = { throw GeneralSecurityException("busy") }
                    ({ fixture.cipher.onEncrypt = {} })
                },
                "writing" to {
                    fixture.onDisk = { throw IOException("disk full") }
                    ({ fixture.onDisk = {} })
                },
                "renaming" to {
                    var block: StoreFixture.Block? = null
                    fixture.onDisk = { block = fixture.blockFile() }
                    (
                        {
                            fixture.onDisk = {}
                            block?.undo()
                        }
                        )
                }
            )
        steps.forEach { (step, fail) ->
            listOf(true, false).forEach { loaded ->
                forEachChange(loaded) { change ->
                    // Nothing is encrypted to sign out.
                    if (step == "encrypting" && change.result == null) return@forEachChange
                    val name = "${change.name}, $step, loaded = $loaded"
                    val repair = fail()

                    assertThrows(name, Exception::class.java) { fixture.run { store.(change.block)() } }

                    assertEquals(name, if (change.movesGeneration) 2 else 0, store.generation)
                    repair()
                    assertHolds(name, alice)
                }
            }
        }
    }

    @Test
    fun changeCancelledBeforeItIsWrittenChangesNothing() = forEachChange { change ->
        if (change.result == null) return@forEachChange
        val gate = Gate()
        fixture.cipher.onEncrypt = gate::pass

        fixture.run {
            val caller = launch { store.(change.block)() }
            gate.awaitArrival()
            caller.cancel()
            gate.open()
            caller.join()
        }

        assertEquals(change.name, if (change.movesGeneration) 2 else 0, store.generation)
        assertHolds(change.name, alice)
    }

    @Test
    fun changeOfACancelledCallerChangesNothing() = forEachChange { change ->
        fixture.run {
            launch {
                cancel()
                store.(change.block)()
            }.join()
        }

        assertEquals(change.name, if (change.movesGeneration) 2 else 0, store.generation)
        assertHolds(change.name, alice)
    }

    @Test
    fun changeCancelledWhileItWaitsChangesNothing() = forEachChange { change ->
        val gate = Gate()
        fixture.onWritten = gate::pass

        fixture.run {
            val first = launch { store.replace(alice.refreshToken, newerAlice) }
            gate.awaitArrival()
            val waiting = launch(start = CoroutineStart.UNDISPATCHED) { store.(change.block)() }
            waiting.cancelAndJoin()
            gate.open()
            first.join()
        }

        assertEquals(change.name, 0, store.generation)
        assertHolds(change.name, newerAlice)
    }

    @Test
    fun changeCancelledWhileItIsWrittenIsFinished() = forEachChange { change ->
        // DataStore cannot stop here: it writes on, whether or not its caller is still there.
        listOf<(Gate) -> Unit>({ fixture.onDisk = it::pass }, { fixture.onWritten = it::pass }).forEach { hold ->
            fixture.run { store.write(alice) }
            val before = store.generation
            val gate = Gate()
            hold(gate)

            var thrown: Throwable? = null
            fixture.run {
                val caller =
                    launch {
                        try {
                            store.(change.block)()
                        } catch (e: CancellationException) {
                            thrown = e
                            throw e
                        }
                    }
                gate.awaitArrival()
                caller.cancel()
                gate.open()
                caller.join()
            }
            fixture.onDisk = {}
            fixture.onWritten = {}

            assertNull("${change.name}: a change that throws must not have happened", thrown)
            assertEquals(change.name, before + if (change.movesGeneration) 2 else 0, store.generation)
            assertEquals(change.name, change.result, read())
        }
        assertHolds(change.name, change.result)
    }

    // The steps of a change

    @Test
    fun generationIsOddWhileASessionStartsOrEnds() = forEachChange { change ->
        val seen = mutableListOf<Pair<Long, SessionTokens?>>()
        // Read from here, in the middle of the change: this must not wait for its end.
        val look = { seen += store.generation to fixture.run { store.read() } }
        fixture.cipher.onEncrypt = look
        fixture.onDisk = look
        fixture.onWritten = look

        fixture.run { store.(change.block)() }

        assertTrue(change.name, seen.size >= 2)
        val during = if (change.movesGeneration) 1L else 0L
        assertEquals(change.name, seen.map { during to alice }, seen)
        assertEquals(change.name, 2 * during, store.generation)
        assertEquals(change.name, change.result, read())
    }

    @Test
    fun stateIsPublishedOnceCallsCanBeMadeInIt() {
        val seen = mutableListOf<Triple<SessionState, Long, SessionTokens?>>()

        @Suppress("InjectDispatcher")
        val scope = CoroutineScope(Dispatchers.Unconfined)
        // Unconfined, so it looks at the store before the store goes on.
        scope.launch {
            store.state.collect {
                if (it != SessionState.Unknown) seen += Triple(it, store.generation, fixture.run { store.read() })
            }
        }

        fixture.run { store.write(alice) }
        fixture.run { store.replace(alice.refreshToken, newerAlice) }
        fixture.run { store.write(bob) }
        fixture.run { store.clearIf(bob.refreshToken) }

        val expected =
            listOf(
                Triple(aliceIsIn, 2L, alice),
                Triple(SessionState.SignedIn("session-bob"), 4L, bob),
                Triple(SessionState.SignedOut, 6L, null)
            )
        assertEquals(expected, seen)
    }

    @Test
    fun loadingPublishesTheStateToo() {
        fixture.run { store.write(alice) }
        fixture.restart()
        assertEquals(SessionState.Unknown, store.state.value)

        read()

        assertEquals(aliceIsIn, store.state.value)
    }

    @Test
    fun callersThatReadDuringTheFirstLoadAllGetTheSession() {
        fixture.run { store.write(alice) }
        fixture.restart()
        val gate = Gate()
        fixture.cipher.onDecrypt = gate::pass

        fixture.run {
            val reads: List<Deferred<SessionTokens?>> = List(5) { async { store.read() } }
            gate.awaitArrival()
            yield()
            assertEquals("Known at once, even now", 0, store.generation)
            gate.open()
            assertEquals(List(5) { alice }, reads.awaitAll())
        }
        assertEquals(1, fixture.cipher.decryptions.get())
    }

    // The visit to the signed-out screens

    /** What [look] sees at each change of this flow, before the store goes on. */
    private fun <T, R> StateFlow<T>.watch(look: (T) -> R): List<R> {
        val seen = mutableListOf<R>()

        @Suppress("InjectDispatcher")
        CoroutineScope(Dispatchers.Unconfined).launch { collect { seen += look(it) } }
        return seen
    }

    @Test
    fun theVisitIsKnownBeforeTheState() {
        assertEquals("", store.visit.value)
        val seen = store.state.watch { it to store.visit.value.isNotEmpty() }

        read()

        assertEquals(listOf(SessionState.Unknown to false, SessionState.SignedOut to true), seen)
    }

    @Test
    fun aSignInAndNothingElseBeginsAnotherVisit() = forEachChange { change ->
        val before = store.visit.value

        fixture.run { store.(change.block)() }

        assertNotEquals(change.name, "", store.visit.value)
        assertEquals(change.name, change.name == "write", store.visit.value != before)
        val after = store.visit.value
        fixture.restart()
        read()
        assertEquals("${change.name}, in the next process", after, store.visit.value)
    }

    @Test
    fun aSignInAndASignOutLeaveNothingOfTheVisitBefore() {
        read()
        val visits =
            List(3) {
                fixture.run { store.write(alice) }
                fixture.run { store.clear() }
                store.visit.value
            }

        assertEquals(visits, visits.distinct())
    }

    /** Or the app would show the next visit, empty and ready to be typed in, on the way to the session. */
    @Test
    fun theNextVisitIsNeverSeenWithoutItsSession() {
        read()
        val before = store.visit.value
        val byVisit = store.visit.watch { (it != before) to store.state.value }
        val byState = store.state.watch { (store.visit.value != before) to it }

        fixture.run { store.write(alice) }

        val expected = listOf(false to SessionState.SignedOut, true to aliceIsIn)
        assertEquals(expected, byVisit)
        assertEquals(expected, byState)
    }

    /** The process can end between the two files. Then the next one must not go on with the visit before. */
    @Test
    fun theNextVisitIsSavedBeforeTheSession() {
        read()
        val before = store.visit.value
        val seen = mutableListOf<String>()
        fixture.onDisk = { seen += fixture.visitFile.readText() }

        fixture.run { store.write(alice) }

        assertNotEquals(before, seen.single())
        assertEquals(store.visit.value, seen.single())
    }

    @Test
    fun aVisitThatIsNotSavedIsANewOne() {
        val losses =
            mapOf<String, () -> Unit>(
                "missing" to { assertTrue(fixture.visitFile.delete()) },
                "empty" to { fixture.visitFile.writeText("") }
            )
        read()
        losses.forEach { (name, lose) ->
            val before = store.visit.value
            fixture.restart()
            lose()

            read()

            val after = store.visit.value
            assertNotEquals(name, "", after)
            assertNotEquals(name, before, after)
            fixture.restart()
            read()
            assertEquals("$name: saved by now", after, store.visit.value)
        }
        assertEquals("Nothing is wrong", emptyList<String>(), fixture.log)
    }

    @Test
    fun aVisitThatCannotBeSavedStopsNoSignIn() {
        assertTrue(File(fixture.visitFile, "in-the-way").mkdirs())
        read()
        val before = store.visit.value
        assertNotEquals("", before)

        fixture.run { store.write(alice) }

        assertNotEquals(before, store.visit.value)
        // The class of the error says enough. The message has no id either, but nobody promises that.
        assertEquals(List(2) { "Visit not saved: java.io.FileNotFoundException" }, fixture.log)
        assertTrue(fixture.visitFile.deleteRecursively())
        assertHolds("write", alice)
    }

    /** A new file can be put in the place of one that cannot be written to. */
    @Test
    fun theVisitBeforeDoesNotComeBackFromAFileThatCannotBeWritten() {
        read()
        val before = store.visit.value
        assertTrue(fixture.visitFile.setReadOnly())

        fixture.run { store.write(alice) }
        fixture.restart()
        read()

        assertNotEquals(before, store.visit.value)
    }

    /** What was typed is still there for the next try. */
    @Test
    fun aSignInThatFailsStaysInItsVisit() {
        val failures =
            mapOf<String, () -> Unit>(
                "encrypting" to { fixture.cipher.onEncrypt = { throw GeneralSecurityException("busy") } },
                "writing" to { fixture.onDisk = { throw IOException("disk full") } }
            )
        failures.forEach { (name, fail) ->
            fixture.restart()
            read()
            val before = store.visit.value
            fail()

            assertThrows(name, Exception::class.java) { fixture.run { store.write(alice) } }

            assertEquals(name, before, store.visit.value)
            assertEquals(name, SessionState.SignedOut, store.state.value)
        }
    }

    @Test
    fun aSignInCancelledBeforeItIsWrittenStaysInItsVisit() {
        read()
        val before = store.visit.value
        val gate = Gate()
        fixture.cipher.onEncrypt = gate::pass

        fixture.run {
            val caller = launch { store.write(alice) }
            gate.awaitArrival()
            caller.cancel()
            gate.open()
            caller.join()
        }

        assertEquals(before, store.visit.value)
        assertEquals("Nor is another one saved", before, fixture.visitFile.readText())
    }

    @Test
    fun aSignInCancelledWhileItIsWrittenEndsTheVisit() {
        listOf<(Gate) -> Unit>({ fixture.onDisk = it::pass }, { fixture.onWritten = it::pass }).forEach { hold ->
            read()
            val before = store.visit.value
            val gate = Gate()
            hold(gate)

            fixture.run {
                val caller = launch { store.write(alice) }
                gate.awaitArrival()
                caller.cancel()
                gate.open()
                caller.join()
            }

            assertNotEquals(before, store.visit.value)
            assertEquals(aliceIsIn, store.state.value)
            assertEquals(store.visit.value, fixture.visitFile.readText())
            fixture.restart()
        }
    }

    /** The way out when the session cannot be read. What was typed before it began has ended with it. */
    @Test
    fun aSignOutWithoutAReadFindsTheVisitToo() {
        fixture.run { store.write(alice) }
        val visit = store.visit.value
        fixture.restart()
        fixture.cipher.onDecrypt = { throw GeneralSecurityException("busy") }
        assertThrows(GeneralSecurityException::class.java) { read() }
        assertEquals("", store.visit.value)
        val seen = store.state.watch { store.visit.value }

        fixture.run { store.clear() }

        assertEquals(listOf("", visit), seen)
    }
}
