package org.norviq.core.datastore

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.Process
import android.security.keystore.KeyInfo
import androidx.test.platform.app.InstrumentationRegistry
import java.io.File
import java.security.KeyStore
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicReference
import javax.crypto.SecretKeyFactory
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.job
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.norviq.core.common.AppEnvironment
import org.norviq.core.common.DefaultDispatcherProvider
import org.norviq.core.network.SessionTokens

private const val ALIAS = "norviq.test"
private const val WAIT_SECONDS = 60L

/** What only the real Keystore can show. `KeystoreCipherTest` covers its failures. */
class KeystoreCipherOnDeviceTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val keyStore = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
    private val cipher = KeystoreCipher(KeystoreKeys(ALIAS))
    private val io = DefaultDispatcherProvider().io
    private val plain = "access-alice-1".encodeToByteArray()

    private fun seal(value: ByteArray = plain) = cipher.encrypt(value, newKey = false)

    @Before
    @After
    fun deleteKey() = keyStore.deleteEntry(ALIAS)

    @Test
    fun opensWhatItSealed() {
        assertArrayEquals(plain, cipher.decrypt(seal()))
        val long = ByteArray(20_000) { it.toByte() }
        assertArrayEquals(long, cipher.decrypt(seal(long)))
    }

    @Test
    fun ivIsNewEachTime() {
        val sealed = List(20) { seal() }

        assertEquals(plain.size + 28, sealed.first().size)
        assertEquals(20, sealed.map { it.take(12) }.distinct().size)
    }

    @Test
    fun keyNeedsNoUnlockedScreenAndCannotBeExported() {
        seal()
        val key = checkNotNull(KeystoreKeys(ALIAS).find())
        val info = SecretKeyFactory.getInstance(key.algorithm, "AndroidKeyStore").getKeySpec(key, KeyInfo::class.java)

        assertEquals(256, (info as KeyInfo).keySize)
        assertFalse(info.isUserAuthenticationRequired)
        assertNull(key.encoded)
    }

    @Test
    fun damagedValueIsLost() {
        val sealed = seal()
        listOf(0, 12, sealed.lastIndex).forEach { i ->
            val damaged = sealed.copyOf().also { it[i] = (it[i] + 1).toByte() }
            assertThrows(UnreadableValueException::class.java) { cipher.decrypt(damaged) }
        }
        assertArrayEquals(plain, cipher.decrypt(sealed))
    }

    @Test
    fun valueOfADeletedKeyIsLostAndTheNextOneIsNot() {
        val sealed = seal()
        keyStore.deleteEntry(ALIAS)

        assertThrows(UnreadableValueException::class.java) { cipher.decrypt(sealed) }
        assertFalse("Reading must not make a key", keyStore.containsAlias(ALIAS))

        assertArrayEquals(plain, cipher.decrypt(seal()))
        assertThrows(UnreadableValueException::class.java) { cipher.decrypt(sealed) }
    }

    @Test
    fun newKeyTakesThePlaceOfTheOldOne() {
        val old = seal()

        val sealed = cipher.encrypt(plain, newKey = true)

        assertArrayEquals(plain, cipher.decrypt(sealed))
        assertArrayEquals(plain, cipher.decrypt(seal()))
        assertThrows(UnreadableValueException::class.java) { cipher.decrypt(old) }
        assertEquals(listOf(ALIAS), keyStore.aliases().toList().filter { it == ALIAS })
    }

    @Test
    fun keyDeletedBetweenFindingAndUsingItIsLost() {
        val sealed = seal()
        val stale =
            object : SecretKeys by KeystoreKeys(ALIAS) {
                override fun find() = KeystoreKeys(ALIAS).find().also { keyStore.deleteEntry(ALIAS) }
            }

        val failure = assertThrows(Exception::class.java) { KeystoreCipher(stale).decrypt(sealed) }
        // Whatever this version of Android makes of it, the next read finds no key.
        println("Deleted in between: $failure, caused by ${failure.cause}")
        assertThrows(UnreadableValueException::class.java) { cipher.decrypt(sealed) }
    }

    /** A process that is gone by the time this one reads. The Gradle task uninstalls the app after each run. */
    @Test
    fun keyMadeOnAnEarlierRunStillOpensItsValue() {
        val answer = AtomicReference<Bundle>()
        val arrived = CountDownLatch(1)
        context.sendOrderedBroadcast(
            Intent(context, EarlierRun::class.java),
            null,
            object : BroadcastReceiver() {
                override fun onReceive(context: Context, intent: Intent) {
                    answer.set(getResultExtras(true))
                    arrived.countDown()
                }
            },
            Handler(Looper.getMainLooper()),
            0,
            null,
            null
        )
        assertTrue("The other process never answered", arrived.await(WAIT_SECONDS, TimeUnit.SECONDS))
        val earlier = answer.get()
        val pid = earlier.getInt("pid")
        assertNotEquals(Process.myPid(), pid)
        Process.killProcess(pid)
        val deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(WAIT_SECONDS)
        while (File("/proc/$pid").exists() && System.nanoTime() < deadline) Thread.yield()
        assertFalse("The other process is still there", File("/proc/$pid").exists())

        assertArrayEquals(plain, cipher.decrypt(checkNotNull(earlier.getByteArray("sealed"))))
    }

    @Test
    fun storeKeepsASessionAcrossARestartUntilTheKeyIsGone() = runBlocking {
        val file = File(context.filesDir, "test/session.bin").also { it.delete() }
        val session =
            SessionTokens("access-alice-1", "refresh-alice-1", null, "session-alice", AppEnvironment.PRODUCTION)

        withStore(file) { it.write(session) }
        assertFalse("alice" in file.readBytes().toString(Charsets.ISO_8859_1))
        withStore(file) { assertEquals(session, it.read()) }

        keyStore.deleteEntry(ALIAS)
        withStore(file) {
            assertNull(it.read())
            assertEquals(0, it.generation)
            it.write(session)
        }
        withStore(file) { assertEquals(session, it.read()) }
    }

    private suspend fun withStore(file: File, block: suspend (EncryptedTokenStore) -> Unit) {
        val scope = CoroutineScope(Job() + io)
        block(EncryptedTokenStore(file, cipher, scope, io))
        scope.coroutineContext.job.cancelAndJoin()
    }
}

/** Seals a value in a process of its own; the manifest of these tests says so. */
class EarlierRun : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val sealed = KeystoreCipher(KeystoreKeys(ALIAS)).encrypt("access-alice-1".encodeToByteArray(), newKey = false)
        getResultExtras(true).apply {
            putInt("pid", Process.myPid())
            putByteArray("sealed", sealed)
        }
    }
}
