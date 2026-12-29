package org.norviq.core.datastore

import javax.crypto.KeyGenerator
import javax.crypto.SecretKey

/** Keys from the JVM, which break and go missing like those of the Keystore. */
internal class FakeKeys : SecretKeys {
    @Volatile var key: SecretKey? = null

    /** Thrown for the key there is, until another takes its place. */
    @Volatile var failure: Exception? = null

    /** Thrown instead of making a key. */
    @Volatile var creationFailure: Exception? = null

    @Volatile var created = 0

    override fun find(): SecretKey? {
        failure?.let { throw it }
        return key
    }

    override fun create(): SecretKey {
        creationFailure?.let { throw it }
        created++
        failure = null
        return KeyGenerator.getInstance("AES").apply { init(256) }.generateKey().also { key = it }
    }
}
