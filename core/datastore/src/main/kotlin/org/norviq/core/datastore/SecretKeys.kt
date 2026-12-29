package org.norviq.core.datastore

import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import java.security.KeyStore
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey

private const val PROVIDER = "AndroidKeyStore"
private const val KEY_BITS = 256

/** Where [KeystoreCipher] gets its key. The JVM has no Android Keystore, so tests there bring their own. */
internal interface SecretKeys {
    /**
     * Null if there is no key. An implementation must not take a Keystore that does not answer for that, as far as it
     * can tell: from Android 12 on it can, and before that [KeystoreKeys] asks in a way that leaves little doubt.
     */
    fun find(): SecretKey?

    /** A new key, in place of any there was. */
    fun create(): SecretKey
}

/** The key called [alias] in the Android Keystore. */
internal class KeystoreKeys(private val alias: String) : SecretKeys {
    override fun find(): SecretKey? = lookUp() ?: run {
        // Before Android 12, getKey also returns null when it cannot reach the Keystore service. Deleting does fail
        // then, and an alias that never existed is safe to delete. If that works, the service is there: ask again.
        open().deleteEntry("$alias.none")
        lookUp()
    }

    private fun lookUp() = open().getKey(alias, null) as SecretKey?

    private fun open() = KeyStore.getInstance(PROVIDER).apply { load(null) }

    /**
     * Usable while the device is locked and without a fingerprint: the app refreshes its session in the
     * background. A change of the lock screen does not invalidate such a key.
     */
    override fun create(): SecretKey {
        val purposes = KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
        val spec =
            KeyGenParameterSpec
                .Builder(alias, purposes)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(KEY_BITS)
                .build()
        return KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, PROVIDER).apply { init(spec) }.generateKey()
    }
}
