package org.norviq.core.datastore

import java.io.InputStream
import java.io.OutputStream
import java.security.Key
import java.security.KeyStoreException
import java.security.KeyStoreSpi
import java.security.Provider
import java.security.Security
import java.security.cert.Certificate
import java.util.Collections
import java.util.Date
import java.util.Enumeration
import javax.crypto.spec.SecretKeySpec
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertThrows
import org.junit.Before
import org.junit.Test

private const val ALIAS = "norviq.test"

/** Which answers of the Keystore count as "there is no key". `KeystoreCipherOnDeviceTest` has the real one. */
class KeystoreKeysTest {
    private val provider = object : Provider("AndroidKeyStore", 1.0, "") {}
    private val keys = KeystoreKeys(ALIAS)
    private val key = SecretKeySpec(ByteArray(32), "AES")

    @Before
    fun startService() {
        provider["KeyStore.AndroidKeyStore"] = FakeService::class.java.name
        Security.addProvider(provider)
        FakeService.entries.clear()
        FakeService.entries[ALIAS] = key
        FakeService.failures = 0
    }

    @After
    fun stopService() = Security.removeProvider(provider.name)

    @Test
    fun findsTheKey() = assertSame(key, keys.find())

    @Test
    fun missingKeyIsMissing() {
        FakeService.entries.remove(ALIAS)

        assertNull(keys.find())
    }

    @Test
    fun serviceThatDoesNotAnswerIsNoMissingKey() {
        FakeService.failures = Int.MAX_VALUE

        assertThrows(KeyStoreException::class.java) { keys.find() }
        assertEquals(mapOf(ALIAS to key), FakeService.entries)
    }

    @Test
    fun serviceThatIsBackStillHasTheKey() {
        FakeService.failures = 1

        assertSame(key, keys.find())
        assertEquals(mapOf(ALIAS to key), FakeService.entries)
    }

    /** Like `AndroidKeyStoreSpi` before Android 12: a failed call is null for `getKey` and throws for `deleteEntry`. */
    class FakeService : KeyStoreSpi() {
        private fun answers() = failures-- <= 0

        override fun engineGetKey(alias: String, password: CharArray?): Key? = if (answers()) entries[alias] else null

        override fun engineDeleteEntry(alias: String) {
            if (!answers()) throw KeyStoreException("Failed to delete entry: $alias")
            entries.remove(alias)
        }

        override fun engineLoad(stream: InputStream?, password: CharArray?) = Unit

        override fun engineAliases(): Enumeration<String> = Collections.enumeration(entries.keys)

        override fun engineContainsAlias(alias: String) = alias in entries

        override fun engineSize() = entries.size

        override fun engineIsKeyEntry(alias: String) = alias in entries

        override fun engineIsCertificateEntry(alias: String) = false

        override fun engineGetCertificateChain(alias: String): Array<Certificate>? = null

        override fun engineGetCertificate(alias: String): Certificate? = null

        override fun engineGetCertificateAlias(certificate: Certificate): String? = null

        override fun engineGetCreationDate(alias: String): Date? = null

        override fun engineSetKeyEntry(alias: String, key: Key, password: CharArray?, chain: Array<Certificate>?) =
            throw UnsupportedOperationException()

        override fun engineSetKeyEntry(alias: String, key: ByteArray, chain: Array<Certificate>?) =
            throw UnsupportedOperationException()

        override fun engineSetCertificateEntry(alias: String, certificate: Certificate) =
            throw UnsupportedOperationException()

        override fun engineStore(stream: OutputStream?, password: CharArray?) = throw UnsupportedOperationException()

        companion object {
            val entries = mutableMapOf<String, Key>()

            /** How many calls from now on do not reach the service. */
            var failures = 0
        }
    }
}
