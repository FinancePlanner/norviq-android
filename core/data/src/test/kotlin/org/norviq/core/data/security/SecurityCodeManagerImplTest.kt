package org.norviq.core.data.security

import java.io.IOException
import java.security.MessageDigest
import java.security.ProviderException
import java.security.SecureRandom
import java.util.Base64
import java.util.Locale
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.norviq.core.data.security.SecurityCodeException.Kind
import org.norviq.core.data.security.SecurityCodeException.Kind.INVALID_CODE
import org.norviq.core.data.security.SecurityCodeException.Kind.NOT_CONFIGURED
import org.norviq.core.data.security.SecurityCodeException.Kind.RANDOM_GENERATION_FAILED
import org.norviq.core.data.security.SecurityCodeException.Kind.VERIFICATION_FAILED

private const val KEY = "app_security_code_hash"
private const val CODE = "123456"
private const val OTHER = "222222"

/** 1 to 6 as they are written in Arabic. To Unicode, and to iOS, they are digits too. */
private const val ARABIC_DIGITS = "\u0661\u0662\u0663\u0664\u0665\u0666"

private fun sha256(text: String) = MessageDigest.getInstance("SHA-256").digest(text.encodeToByteArray())
    .joinToString("") { "%02x".format(Locale.ROOT, it) }

/** Gives only ones, then only twos, and so on. */
private class CountingRandom : SecureRandom() {
    var failure: RuntimeException? = null
    private var calls = 0

    override fun nextBytes(bytes: ByteArray) {
        failure?.let { throw it }
        calls++
        bytes.fill(calls.toByte())
    }
}

@OptIn(ExperimentalCoroutinesApi::class)
class SecurityCodeManagerImplTest {
    private val store = FakeValueStore()
    private val random = CountingRandom()
    private val log = mutableListOf<String>()

    /** What the end of a session has begun goes on only when the test says so, however late that is. */
    private val background = TestScope()
    private val manager = SecurityCodeManagerImpl(store, random, background, log::add)

    private suspend fun failureOf(call: suspend SecurityCodeManager.() -> Unit): Throwable? =
        runCatching { manager.call() }.exceptionOrNull()

    private suspend fun kindOf(call: suspend SecurityCodeManager.() -> Unit): Kind? =
        (failureOf(call) as? SecurityCodeException)?.kind

    @Test
    fun theCodeThatWasSetIsRightAndAnotherIsNot() = runTest {
        assertFalse(manager.isEnabled())

        manager.setCode(CODE)

        assertTrue(manager.isEnabled())
        assertTrue(manager.verify(CODE))
        assertFalse(manager.verify("654321"))
    }

    @Test
    fun onlySixDigitsAreACode() = runTest {
        val wrong = listOf("", "12345", "1234567", "12a456", "12345 ", ARABIC_DIGITS)
        wrong.forEach { assertEquals(it, INVALID_CODE, kindOf { setCode(it) }) }
        assertFalse(manager.isEnabled())

        manager.setCode(CODE)
        wrong.forEach {
            assertEquals(it, INVALID_CODE, kindOf { verify(it) })
            assertEquals(it, INVALID_CODE, kindOf { changeCode(CODE, it) })
        }

        assertTrue("It has stayed", manager.verify(CODE))
    }

    @Test
    fun aCodeIsChangedAndRemoved() = runTest {
        manager.setCode(CODE)

        manager.changeCode(CODE, OTHER)
        assertFalse(manager.verify(CODE))
        assertTrue(manager.verify(OTHER))

        manager.removeCode(OTHER)
        assertFalse(manager.isEnabled())
    }

    @Test
    fun whoeverDoesNotKnowTheCodeNeitherChangesNorRemovesIt() = runTest {
        manager.setCode(CODE)

        assertEquals(VERIFICATION_FAILED, kindOf { changeCode("000000", OTHER) })
        assertEquals(VERIFICATION_FAILED, kindOf { removeCode("000000") })

        assertTrue(manager.verify(CODE))
    }

    @Test
    fun withoutACodeThereIsNothingToCompareWith() = runTest {
        assertEquals(NOT_CONFIGURED, kindOf { verify(CODE) })
        assertEquals(NOT_CONFIGURED, kindOf { changeCode(CODE, OTHER) })
        assertEquals(NOT_CONFIGURED, kindOf { removeCode(CODE) })

        assertFalse(manager.isEnabled())
    }

    /** The salt goes into the hash as it is written, not as the bytes it stands for. */
    @Test
    fun theHashIsThatOfIos() = runTest {
        store.saved[KEY] = """{"salt":"c2FsdA==","hash":"${sha256("c2FsdA==:$CODE")}"}"""

        assertTrue(manager.verify(CODE))
        assertFalse(manager.verify(OTHER))
    }

    @Test
    fun saltAndHashAreAllThatIsSaved() = runTest {
        manager.setCode(CODE)

        assertEquals(setOf(KEY), store.saved.keys)
        val saved = Json.parseToJsonElement(store.saved.getValue(KEY)).jsonObject
            .mapValues { it.value.jsonPrimitive.content }
        assertEquals(setOf("salt", "hash"), saved.keys)
        val salt = saved.getValue("salt")
        assertArrayEquals(ByteArray(32) { 1 }, Base64.getDecoder().decode(salt))
        assertEquals(sha256("$salt:$CODE"), saved["hash"])
    }

    @Test
    fun everyCodeHasASaltOfItsOwn() = runTest {
        manager.setCode(CODE)
        val first = store.saved.getValue(KEY)

        manager.setCode(CODE)

        assertNotEquals(first, store.saved.getValue(KEY))
    }

    @Test
    fun withoutARandomSaltTheCodeOfBeforeStays() = runTest {
        manager.setCode(CODE)
        random.failure = ProviderException("no numbers")

        assertEquals(RANDOM_GENERATION_FAILED, kindOf { changeCode(CODE, OTHER) })

        assertTrue(manager.verify(CODE))
    }

    @Test
    fun theCodeGoesWithTheSession() = runTest {
        manager.setCode(CODE)
        assertTrue(manager.isEnabled())

        manager.onDidInvalidate()

        assertFalse(manager.isEnabled())
    }

    /** Whoever holds things up: the removal has its place in the queue as soon as the end is told. */
    @Test
    fun theEndOfASessionNeverTakesACodeThatIsSetAfterIt() = runTest {
        manager.setCode(CODE)
        val calls = mutableListOf<String>()
        val reading = CompletableDeferred<Unit>()
        store.during = {
            calls += it
            if (it == "get") reading.await()
        }
        launch { manager.isEnabled() }
        runCurrent()

        manager.onDidInvalidate()
        launch {
            // As a sign-in does, and then its user.
            manager.forget()
            manager.setCode(OTHER)
        }
        runCurrent()
        assertEquals(listOf("get"), calls)
        reading.complete(Unit)
        repeat(3) {
            runCurrent()
            background.runCurrent()
        }

        assertEquals(listOf("get", "remove", "remove", "set"), calls)
        assertTrue(manager.verify(OTHER))
    }

    @Test
    fun forgettingNeverFails() = runTest {
        manager.forget()
        assertEquals(emptyList<String>(), log)

        manager.setCode(CODE)
        listOf(IOException("private"), IllegalStateException("private")).forEach { failure ->
            store.during = { throw failure }
            manager.forget()
            manager.onDidInvalidate()
        }

        val expected = listOf("java.io.IOException", "java.lang.IllegalStateException").flatMap { listOf(it, it) }
        assertEquals(expected.map { "Security code not removed: $it" }, log)
    }

    @Test
    fun aCancelledCallToForgetIsNoFailureAndDoesNotGoOn() = runTest {
        store.during = { awaitCancellation() }
        var hasGoneOn = false
        val call = launch {
            manager.forget()
            hasGoneOn = true
        }
        runCurrent()

        call.cancel()
        runCurrent()

        assertFalse(hasGoneOn)
        assertEquals(emptyList<String>(), log)
    }

    @Test
    fun aFaultThatMayPassIsNotTakenForNoCode() = runTest {
        manager.setCode(CODE)
        val saved = store.saved.toMap()
        store.during = { if (it == "get") throw IOException("Keystore is busy") }

        assertTrue(manager.isEnabled())
        assertEquals(listOf("Security code not read: java.io.IOException"), log)
        val calls = listOf<suspend SecurityCodeManager.() -> Unit>(
            { verify(CODE) },
            { changeCode(CODE, OTHER) },
            { removeCode(CODE) }
        )
        calls.forEach { assertEquals(IOException::class.java, failureOf(it)?.javaClass) }
        assertEquals(saved, store.saved)

        store.during = {}
        assertTrue(manager.verify(CODE))
        manager.changeCode(CODE, OTHER)
        assertTrue(manager.verify(OTHER))
    }

    @Test
    fun aChangeThatCannotBeSavedLeavesTheCodeOfBefore() = runTest {
        manager.setCode(CODE)
        store.during = { if (it != "get") throw IOException("disk full") }
        val calls = listOf<suspend SecurityCodeManager.() -> Unit>(
            { setCode(OTHER) },
            { changeCode(CODE, OTHER) },
            { removeCode(CODE) }
        )

        calls.forEach { assertEquals(IOException::class.java, failureOf(it)?.javaClass) }

        assertTrue(manager.verify(CODE))
    }

    /** As one that the Keystore has lost. A new one takes its place. */
    @Test
    fun aDamagedCodeIsNone() = runTest {
        listOf("private", "{}", """{"salt":"private"}""").forEach {
            store.saved[KEY] = it

            assertFalse(it, manager.isEnabled())
            assertEquals(it, NOT_CONFIGURED, kindOf { verify(CODE) })
        }
        assertEquals(setOf("Saved security code is damaged"), log.toSet())

        manager.setCode(CODE)
        assertTrue(manager.verify(CODE))
    }

    @Test
    fun allCallsTakeTurns() = runTest {
        manager.setCode(CODE)
        val saving = CompletableDeferred<Unit>()
        store.during = { if (it == "set") saving.await() }
        val change = launch { manager.changeCode(CODE, OTHER) }
        runCurrent()
        val calls = listOf<suspend SecurityCodeManager.() -> Unit>(
            { isEnabled() },
            { verify(OTHER) },
            { changeCode(OTHER, CODE) },
            { removeCode(CODE) },
            { setCode(CODE) },
            { forget() }
        )
        // One that does not wait finds the code of before, and fails.
        val others = calls.map { call -> launch { manager.call() } }
        runCurrent()
        assertTrue(others.none { it.isCompleted })

        saving.complete(Unit)
        runCurrent()

        assertTrue((others + change).all { it.isCompleted })
        assertEquals(emptyMap<String, String>(), store.saved)
    }
}
