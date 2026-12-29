package org.norviq.core.datastore

import android.os.Build
import android.security.KeyStoreException
import android.security.keystore.KeyPermanentlyInvalidatedException
import android.security.keystore.UserNotAuthenticatedException
import java.security.InvalidKeyException
import java.security.ProviderException
import java.security.UnrecoverableKeyException
import javax.crypto.AEADBadTagException
import javax.crypto.BadPaddingException
import javax.crypto.IllegalBlockSizeException
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

// The codes Android's own KeyStoreException is made with. The public ones come out of getNumericErrorCode().
private const val KEY_NOT_FOUND = 7
private const val VALUE_CORRUPTED = 8
private const val SYSTEM_ERROR = 4
private const val LOCKED = 2
private const val INVALID_KEY_BLOB = -33

/** Real AES, with keys from the JVM. `KeystoreCipherOnDeviceTest` has the real Keystore. */
@RunWith(RobolectricTestRunner::class)
class KeystoreCipherTest {
    private val keys = FakeKeys()
    private val cipher = KeystoreCipher(keys)
    private val api = Build.VERSION.SDK_INT
    private val plain = "access-alice-1".encodeToByteArray()

    private fun seal(value: ByteArray = plain) = cipher.encrypt(value, newKey = false)

    /** Android's own version number, which decides what its exceptions mean. */
    private fun runOn(api: Int) = Build.VERSION::class.java.getField("SDK_INT").setInt(null, api)

    @After
    fun runOnTheUsualVersion() = runOn(api)

    /** `new KeyStoreException(code, message)`, which apps cannot call. */
    private fun keystoreFailure(code: Int): Exception = KeyStoreException::class.java
        .getDeclaredConstructor(Int::class.java, String::class.java)
        .apply { isAccessible = true }
        .newInstance(code, "code $code")

    @Test
    fun opensWhatItSealedWithOneKey() {
        repeat(3) { assertArrayEquals(plain, cipher.decrypt(seal())) }

        assertEquals(1, keys.created)
        assertEquals(0, cipher.decrypt(seal(ByteArray(0))).size)
    }

    @Test
    fun sealedValueShowsNothingAndIsNewEachTime() {
        val sealed = List(100) { seal() }

        assertEquals("12 bytes of IV and 16 of tag", plain.size + 28, sealed.first().size)
        assertEquals(100, sealed.map { it.take(12) }.distinct().size)
        assertEquals(100, sealed.map { it.drop(12) }.distinct().size)
        sealed.forEach { assertFalse("alice" in it.toString(Charsets.ISO_8859_1)) }
    }

    @Test
    fun damagedValueIsLost() {
        val sealed = seal()
        val damaged =
            sealed.indices.map { i -> sealed.copyOf().also { it[i] = (it[i] + 1).toByte() } } +
                listOf(
                    sealed.copyOf(sealed.size - 1),
                    sealed.copyOf(27),
                    sealed.copyOf(12),
                    sealed.copyOf(1),
                    ByteArray(0)
                )

        damaged.forEach { assertThrows(UnreadableValueException::class.java) { cipher.decrypt(it) } }
        assertArrayEquals(plain, cipher.decrypt(sealed))
    }

    @Test
    fun missingKeyIsNotReplacedToRead() {
        val sealed = seal()
        keys.key = null

        assertThrows(UnreadableValueException::class.java) { cipher.decrypt(sealed) }

        assertNull(keys.key)
        assertEquals(1, keys.created)
        assertArrayEquals(plain, cipher.decrypt(seal()))
    }

    @Test
    fun valueOfAnEarlierKeyIsLost() {
        val sealed = seal()
        keys.create()

        assertThrows(UnreadableValueException::class.java) { cipher.decrypt(sealed) }
    }

    /** How `getKey` reports a key it has but cannot load. */
    private fun unloadable(code: Int): Exception = UnrecoverableKeyException(
        "Failed to obtain information about key"
    ).initCause(keystoreFailure(code)) as Exception

    /** How `getKey` reports [KeyPermanentlyInvalidatedException] from Android 12 on: without a cause. */
    private fun invalidated() = UnrecoverableKeyException("User changed or deleted their auth credentials")

    /** How `Cipher.init` reports whatever has no exception of its own. */
    private fun unusable(code: Int) = InvalidKeyException("Keystore operation failed", keystoreFailure(code))

    /** How `Cipher.doFinal` reports a key that was deleted after `Cipher.init`. */
    private fun unfinished() = IllegalBlockSizeException().apply { initCause(keystoreFailure(KEY_NOT_FOUND)) }

    @Test
    fun permanentFailuresLoseTheValueButNotTheNextOne() {
        val failures =
            listOf(26, 28, 30, 31, 33, 36).flatMap {
                listOf(
                    it to KeyPermanentlyInvalidatedException(),
                    it to AEADBadTagException()
                )
            } +
                listOf(31, 32, 33, 34, 36).map { it to invalidated() } +
                listOf(33, 34, 36).flatMap {
                    listOf(
                        it to unloadable(VALUE_CORRUPTED),
                        it to unusable(VALUE_CORRUPTED),
                        it to unfinished()
                    )
                }
        failures.forEach { (api, failure) ->
            runOn(api)
            val sealed = seal()
            keys.failure = failure
            val lost = assertThrows("$failure on $api", UnreadableValueException::class.java) { cipher.decrypt(sealed) }
            assertSame(failure, lost.cause)

            val created = keys.created
            assertArrayEquals("$failure on $api", plain, cipher.decrypt(seal()))
            assertEquals(created + 1, keys.created)
        }
    }

    @Test
    fun everyOtherFailurePasses() {
        val anywhere =
            listOf(
                unloadable(SYSTEM_ERROR),
                unloadable(INVALID_KEY_BLOB),
                unusable(LOCKED),
                unusable(INVALID_KEY_BLOB),
                UserNotAuthenticatedException(),
                BadPaddingException(),
                ProviderException("Keystore is gone"),
                NullPointerException("No Keystore service"),
                IllegalStateException()
            )
        // Before Android 13 an app cannot read the code, and before 12 no cause means no known algorithm.
        val unclear =
            listOf(26, 28, 30, 31, 32).flatMap {
                listOf(
                    it to unloadable(VALUE_CORRUPTED),
                    it to unusable(VALUE_CORRUPTED),
                    it to unfinished()
                )
            } +
                listOf(26, 28, 30).map { it to UnrecoverableKeyException("Key algorithm unknown") }
        val sealed = seal()
        (listOf(26, 30, 32, 36).flatMap { api -> anywhere.map { api to it } } + unclear).forEach { (api, failure) ->
            runOn(api)
            keys.failure = failure
            assertSame("$api", failure, assertThrows(Exception::class.java) { cipher.decrypt(sealed) })
            assertSame("$api", failure, assertThrows(Exception::class.java) { seal() })

            keys.failure = null
            assertArrayEquals(plain, cipher.decrypt(sealed))
        }
        assertEquals("The key that opens the value has to stay", 1, keys.created)
        assertTrue(keys.key != null)
    }

    @Test
    fun newKeyIsMadeWithoutLookingAtTheOldOne() {
        val old = seal()
        keys.failure = ProviderException("Broken for good, and nobody can tell")

        val sealed = cipher.encrypt(plain, newKey = true)

        assertArrayEquals(plain, cipher.decrypt(sealed))
        assertThrows(UnreadableValueException::class.java) { cipher.decrypt(old) }
        assertEquals(2, keys.created)
    }
}
