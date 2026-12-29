package org.norviq.core.datastore

import android.os.Build
import android.security.KeyStoreException
import android.security.keystore.KeyPermanentlyInvalidatedException
import java.security.UnrecoverableKeyException
import javax.crypto.AEADBadTagException
import javax.crypto.Cipher
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

private const val TRANSFORMATION = "AES/GCM/NoPadding"
private const val IV_BYTES = 12
private const val TAG_BYTES = 16

/** AES-256-GCM with a key that never leaves the Android Keystore. A sealed value is the IV, the ciphertext, the tag. */
internal class KeystoreCipher(private val keys: SecretKeys) : ValueCipher {
    @Suppress("TooGenericExceptionCaught")
    @Synchronized
    override fun encrypt(plain: ByteArray, newKey: Boolean): ByteArray = try {
        seal(plain, (if (newKey) null else keys.find()) ?: keys.create())
    } catch (e: Exception) {
        // Nothing sealed with this key can be read any more.
        if (e.isPermanent()) seal(plain, keys.create()) else throw e
    }

    @Suppress("TooGenericExceptionCaught")
    override fun decrypt(sealed: ByteArray): ByteArray = try {
        // Never with a new key: that could not open anything.
        if (sealed.size < IV_BYTES + TAG_BYTES) null else keys.find()?.let { open(sealed, it) }
    } catch (e: Exception) {
        throw if (e.isPermanent()) UnreadableValueException(e) else e
    } ?: throw UnreadableValueException()

    private fun seal(plain: ByteArray, key: SecretKey): ByteArray {
        val cipher = Cipher.getInstance(TRANSFORMATION)
        // The Keystore picks the IV, and refuses one from the app.
        cipher.init(Cipher.ENCRYPT_MODE, key)
        check(cipher.iv.size == IV_BYTES) { "IV of ${cipher.iv.size} bytes" }
        return cipher.iv + cipher.doFinal(plain)
    }

    private fun open(sealed: ByteArray, key: SecretKey): ByteArray {
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(TAG_BYTES * Byte.SIZE_BITS, sealed, 0, IV_BYTES))
        return cipher.doFinal(sealed, IV_BYTES, sealed.size - IV_BYTES)
    }
}

/**
 * Whether what was sealed can never be opened again: the key is gone or invalidated, or the tag is wrong. Only what
 * Android's own code uses for nothing else counts. All others may pass, and must not cost anyone the session; if one
 * never does, signing out and in again makes a new key.
 */
private fun Throwable.isPermanent(): Boolean = generateSequence(this) { it.cause }.any {
    it is KeyPermanentlyInvalidatedException ||
        it is AEADBadTagException ||
        it.saysTheKeyIsInvalidated() ||
        it.saysTheKeyIsLost()
}

/**
 * From Android 12 on, `getKey` turns [KeyPermanentlyInvalidatedException] into this one and drops the cause. Whatever
 * may pass has one. Older versions report every failure with a cause, whose code an app cannot read.
 */
private fun Throwable.saysTheKeyIsInvalidated(): Boolean =
    Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && this is UnrecoverableKeyException && cause == null

/** Android 13 is the first version that lets an app read the code. */
private fun Throwable.saysTheKeyIsLost(): Boolean = Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
    this is KeyStoreException &&
    (
        numericErrorCode == KeyStoreException.ERROR_KEY_DOES_NOT_EXIST ||
            numericErrorCode == KeyStoreException.ERROR_KEY_CORRUPTED
        )
