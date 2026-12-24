package org.norviq.core.datastore

import android.security.KeyStoreException
import android.security.keystore.KeyPermanentlyInvalidatedException
import android.security.keystore.UserNotAuthenticatedException
import java.security.InvalidKeyException
import java.security.ProviderException
import java.security.UnrecoverableKeyException
import javax.crypto.AEADBadTagException
import javax.crypto.BadPaddingException
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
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
private const val KEY_PERMANENTLY_INVALIDATED = 17
private const val SYSTEM_ERROR = 4
private const val LOCKED = 2

/** Real AES, with keys from the JVM. `KeystoreCipherOnDeviceTest` has the real Keystore. */
@RunWith(RobolectricTestRunner::class)
class KeystoreCipherTest {
    private class FakeKeys : SecretKeys {
        var key: SecretKey? = null
        var failure: Exception? = null
        var created = 0

        override fun find(): SecretKey? = failure?.let { throw it } ?: key

        override fun create(): SecretKey {
            created++
            failure = null
            return KeyGenerator.getInstance("AES").apply { init(256) }.generateKey().also { key = it }
        }
    }

    private val keys = FakeKeys()
    private val cipher = KeystoreCipher(keys)
    private val plain = "access-alice-1".encodeToByteArray()

    /** `new KeyStoreException(code, message)`, which apps cannot call. */
    private fun keystoreFailure(code: Int): Exception = KeyStoreException::class.java
        .getDeclaredConstructor(Int::class.java, String::class.java)
        .apply { isAccessible = true }
        .newInstance(code, "code $code")

    @Test
    fun opensWhatItSealedWithOneKey() {
        repeat(3) { assertArrayEquals(plain, cipher.decrypt(cipher.encrypt(plain))) }

        assertEquals(1, keys.created)
        assertEquals(0, cipher.decrypt(cipher.encrypt(ByteArray(0))).size)
    }

    @Test
    fun sealedValueShowsNothingAndIsNewEachTime() {
        val sealed = List(100) { cipher.encrypt(plain) }

        assertEquals("12 bytes of IV and 16 of tag", plain.size + 28, sealed.first().size)
        assertEquals(100, sealed.map { it.take(12) }.distinct().size)
        assertEquals(100, sealed.map { it.drop(12) }.distinct().size)
        sealed.forEach { assertFalse("alice" in it.toString(Charsets.ISO_8859_1)) }
    }

    @Test
    fun damagedValueIsLost() {
        val sealed = cipher.encrypt(plain)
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
        val sealed = cipher.encrypt(plain)
        keys.key = null

        assertThrows(UnreadableValueException::class.java) { cipher.decrypt(sealed) }

        assertNull(keys.key)
        assertEquals(1, keys.created)
        assertArrayEquals(plain, cipher.decrypt(cipher.encrypt(plain)))
    }

    @Test
    fun valueOfAnEarlierKeyIsLost() {
        val sealed = cipher.encrypt(plain)
        keys.create()

        assertThrows(UnreadableValueException::class.java) { cipher.decrypt(sealed) }
    }

    @Test
    fun permanentFailuresLoseTheValueButNotTheNextOne() {
        val failures =
            listOf(
                KeyPermanentlyInvalidatedException(),
                AEADBadTagException(),
                // As Keystore wraps them.
                UnrecoverableKeyException().initCause(keystoreFailure(KEY_NOT_FOUND)) as Exception,
                UnrecoverableKeyException().initCause(keystoreFailure(KEY_PERMANENTLY_INVALIDATED)) as Exception,
                ProviderException(InvalidKeyException(keystoreFailure(VALUE_CORRUPTED)))
            )
        failures.forEach { failure ->
            val sealed = cipher.encrypt(plain)
            keys.failure = failure
            val lost = assertThrows(UnreadableValueException::class.java) { cipher.decrypt(sealed) }
            assertSame(failure, lost.cause)

            val created = keys.created
            assertArrayEquals("$failure", plain, cipher.decrypt(cipher.encrypt(plain)))
            assertEquals(created + 1, keys.created)
        }
    }

    @Test
    fun everyOtherFailurePasses() {
        val failures =
            listOf(
                UnrecoverableKeyException(),
                UnrecoverableKeyException().initCause(keystoreFailure(SYSTEM_ERROR)) as Exception,
                InvalidKeyException(keystoreFailure(LOCKED)),
                UserNotAuthenticatedException(),
                BadPaddingException(),
                ProviderException("Keystore is gone"),
                IllegalStateException()
            )
        val sealed = cipher.encrypt(plain)
        failures.forEach { failure ->
            keys.failure = failure
            assertSame(failure, assertThrows(Exception::class.java) { cipher.decrypt(sealed) })
            assertSame(failure, assertThrows(Exception::class.java) { cipher.encrypt(plain) })

            keys.failure = null
            assertArrayEquals(plain, cipher.decrypt(sealed))
        }
        assertEquals("The key that opens the value has to stay", 1, keys.created)
        assertTrue(keys.key != null)
    }
}
