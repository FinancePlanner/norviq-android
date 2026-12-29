package org.norviq.core.datastore

import androidx.datastore.core.DataStore
import java.io.IOException
import java.security.GeneralSecurityException
import java.security.ProviderException
import java.util.Base64
import javax.crypto.AEADBadTagException
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.launch
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** Real AES, with keys from the JVM that break like those of the Keystore. */
@RunWith(RobolectricTestRunner::class)
class SecureValueStoreTest {
    @get:Rule
    internal val fixture = StoreFileFixture("security_code.bin")
    private val keys = FakeKeys()
    private lateinit var store: SecureValueStore

    /** Nobody can tell this from a fault that passes. */
    private val unclear = ProviderException("Keystore is busy")

    @Before
    fun start() = restart()

    /** The store as a new process makes it. */
    private fun restart(
        cipher: ValueCipher = KeystoreCipher(keys),
        file: DataStore<Map<String, ByteArray>> = openFile()
    ) {
        store = SealedValueStore(file, cipher, fixture.io, fixture.log::add)
    }

    private fun openFile() = fixture.open(::sealedValuesFile)

    private fun get(key: String = "k"): String? = fixture.run { store.get(key) }

    private fun set(value: String, key: String = "k") = fixture.run { store.set(key, value) }

    private fun remove(key: String = "k") = fixture.run { store.remove(key) }

    /** What is in the file, still sealed. */
    private fun sealed(): Map<String, ByteArray> = fixture.run { SealedValues.readFrom(fixture.file.inputStream()) }

    private fun assertSaved(expected: String?, key: String = "k") {
        assertEquals(expected, get(key))
        restart()
        assertEquals(expected, get(key))
    }

    @Test
    fun aValueIsThereInTheNextProcess() {
        assertNull(get())
        assertFalse("Asking saves nothing", fixture.file.exists())

        listOf("v", "", """{"salt":"é"}""").forEach {
            set(it)
            assertSaved(it)
        }
        assertNull(get("other"))
        assertEquals("One key for all of them", 1, keys.created)
    }

    @Test
    fun theFileShowsNothingOfAValue() {
        val value = "0123456789abcdefghij"
        set(value)

        val text = fixture.file.readText()
        val bytes = value.encodeToByteArray()
        // The file has bytes as numbers, so the text alone would be missing whether or not they are sealed.
        listOf(value, bytes.joinToString(","), Base64.getEncoder().encodeToString(bytes))
            .forEach { assertFalse(it, it in text) }
        assertArrayEquals(bytes, KeystoreCipher(keys).decrypt(sealed().getValue("k")))
    }

    @Test
    fun aValueIsRemovedAndTheOthersStay() {
        set("v")
        set("w", key = "other")

        remove()
        remove("nobody")

        assertSaved(null)
        assertSaved("w", key = "other")
        assertEquals(setOf("other"), sealed().keys)
    }

    @Test
    fun aLostValueIsDeletedAndTheOthersStay() {
        set("w", key = "other")
        set("secret")
        val damaged = sealed().getValue("k").copyOf().also { it[it.lastIndex]++ }
        val file = openFile()
        fixture.run { file.updateData { it + ("k" to damaged) } }
        restart()

        assertNull(get())

        assertEquals(listOf("Lost value dropped: ${AEADBadTagException::class.java.name}"), fixture.log)
        assertEquals(setOf("other"), sealed().keys)
        set("next")
        assertSaved("next")
        assertSaved("w", key = "other")
    }

    @Test
    fun aValueWhoseKeyIsGoneIsLost() {
        set("secret")
        keys.key = null
        restart()

        assertNull(get())

        assertEquals(listOf("Lost value dropped: ${UnreadableValueException::class.java.name}"), fixture.log)
        assertEquals(emptySet<String>(), sealed().keys)
        set("next")
        assertSaved("next")
    }

    @Test
    fun aLostValueThatCannotBeDeletedIsNullToo() {
        set("secret")
        keys.key = null
        val real = openFile()
        val full =
            object : DataStore<Map<String, ByteArray>> by real {
                override suspend fun updateData(
                    transform: suspend (t: Map<String, ByteArray>) -> Map<String, ByteArray>
                ) = real.updateData { old ->
                    transform(old).also { if (it !== old) throw IOException("disk full") }
                }
            }
        restart(file = full)

        repeat(2) { assertNull(get()) }
        assertEquals(setOf("k"), sealed().keys)
    }

    /** Or a security code would count as not set up, and the app would open without it. */
    @Test
    fun aFaultThatMayPassIsNoMissingValue() {
        set("secret")
        val saved = fixture.file.readBytes()
        listOf(unclear, GeneralSecurityException("secret"), IllegalStateException("secret")).forEach {
            keys.failure = it

            repeat(2) { _ ->
                val failure = assertThrows(it.javaClass.name, IOException::class.java) { get() }

                val text = failure.stackTraceToString()
                assertTrue("It says what failed: $text", it.javaClass.name in text)
                assertFalse("The causes are in it too: $text", "secret" in text)
            }

            assertArrayEquals(saved, fixture.file.readBytes())
            keys.failure = null
            assertEquals("secret", get())
        }
        assertEquals("Whoever asks is told", emptyList<String>(), fixture.log)
    }

    @Test
    fun theKeyStaysAsLongAsAValueIsSaved() {
        set("secret")
        keys.failure = unclear

        assertThrows(IOException::class.java) { set("next") }

        assertEquals(1, keys.created)
        keys.failure = null
        assertSaved("secret")
    }

    @Test
    fun removingIsAlwaysAWayOut() {
        set("secret")
        restart()
        keys.failure = unclear
        keys.creationFailure = ProviderException("No new ones either")

        remove()

        assertSaved(null)
        assertThrows(IOException::class.java) { set("next") }
        keys.creationFailure = null
        set("next")
        assertSaved("next")
    }

    @Test
    fun aDamagedFileHasNothingInItAndCanBeWrittenAgain() {
        listOf("", "\uFFFF", "[]", """{"k":"secret"}""", """{"k":[1,2""", """{"k":[1000]}""").forEach {
            fixture.file.writeText(it)
            fixture.log.clear()
            restart()

            assertNull(it, get())
            assertEquals(
                it,
                listOf("security_code.bin damaged: androidx.datastore.core.CorruptionException"),
                fixture.log
            )

            set("next")
            assertSaved("next")
        }
    }

    @Test
    fun aFileThatCannotBeReadKeepsTheValueForTheNextTime() {
        set("secret")
        restart()

        fixture.whileUnreadable {
            assertThrows(IOException::class.java) { get() }
            assertThrows(IOException::class.java) { set("next") }
            assertThrows(IOException::class.java) { remove() }
        }

        assertSaved("secret")
    }

    /** The user sets a code while the app finds that the one before is lost. */
    @Test
    fun aNewValueIsNotDeletedWithTheLostOneBefore() {
        val cipher = FakeCipher()
        restart(cipher)
        set("secret")
        val gate = Gate()
        cipher.onDecrypt = {
            gate.pass()
            throw UnreadableValueException()
        }

        fixture.run {
            val reader = launch { store.get("k") }
            gate.awaitArrival()
            val writer = launch(start = CoroutineStart.UNDISPATCHED) { store.set("k", "next") }
            gate.open()
            reader.join()
            writer.join()
        }

        cipher.onDecrypt = {}
        assertEquals("next", get())
    }
}
