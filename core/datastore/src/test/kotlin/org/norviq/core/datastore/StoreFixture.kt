package org.norviq.core.datastore

import androidx.datastore.core.DataStore
import androidx.datastore.core.DataStoreFactory
import androidx.datastore.core.Serializer
import java.io.File
import java.io.InputStream
import java.io.OutputStream
import java.time.Instant
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.job
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertTrue
import org.junit.rules.TemporaryFolder
import org.norviq.core.common.AppEnvironment
import org.norviq.core.common.DefaultDispatcherProvider
import org.norviq.core.network.SessionTokens

internal const val WAIT_SECONDS = 10L

/** An [EncryptedTokenStore] on a real file, with hooks at every step of a write. [restart] starts a new process. */
internal class StoreFixture : TemporaryFolder() {
    private val dispatchers = DefaultDispatcherProvider()
    private lateinit var process: Job
    lateinit var file: File
    lateinit var visitFile: File
    lateinit var cipher: FakeCipher
    lateinit var store: EncryptedTokenStore
    val log = CopyOnWriteArrayList<String>()

    /** Runs while DataStore writes its temporary file, before that one replaces [file]. */
    @Volatile var onDisk: () -> Unit = {}

    /** Runs once a change is in the file, and the store does not know that yet. */
    @Volatile var onWritten: () -> Unit = {}

    override fun before() {
        super.before()
        file = File(root, "session/session.bin")
        visitFile = File(root, "session/visit")
        process = Job()
        restart()
    }

    override fun after() {
        stop()
        super.after()
    }

    /** The new process has a [FakeCipher], or another one [with] its keys. */
    fun restart(with: ValueCipher? = null) {
        stop()
        onDisk = {}
        onWritten = {}
        process = Job()
        cipher = FakeCipher()
        store =
            EncryptedTokenStore(
                hookedFile(),
                VisitFile(visitFile, log::add),
                with ?: cipher,
                dispatchers.io,
                log::add
            )
    }

    private fun stop() = runBlocking { process.cancelAndJoin() }

    private fun hookedFile(): DataStore<ByteArray> {
        val serializer =
            object : Serializer<ByteArray> by SealedBytes {
                override suspend fun writeTo(t: ByteArray, output: OutputStream) {
                    onDisk()
                    SealedBytes.writeTo(t, output)
                }

                override suspend fun readFrom(input: InputStream): ByteArray = SealedBytes.readFrom(input)
            }
        val real = DataStoreFactory.create(serializer, scope = CoroutineScope(process + dispatchers.io)) { file }
        return object : DataStore<ByteArray> by real {
            override suspend fun updateData(transform: suspend (t: ByteArray) -> ByteArray): ByteArray {
                var changed = false
                return real.updateData { old -> transform(old).also { changed = it !== old } }
                    .also { if (changed) onWritten() }
            }
        }
    }

    /** Puts a directory where the file should be: it can be neither read nor replaced until this is undone. */
    fun blockFile(): Block {
        val aside = File(root, "aside")
        val existed = file.renameTo(aside)
        check(File(file, "in-the-way").mkdirs())
        return Block {
            check(file.deleteRecursively())
            if (existed) check(aside.renameTo(file))
        }
    }

    class Block(val undo: () -> Unit)

    /** Runs [block] on real threads and fails instead of hanging if something deadlocks. */
    fun <T> run(block: suspend CoroutineScope.() -> T): T =
        runBlocking(dispatchers.default) { withTimeout(2 * WAIT_SECONDS * 1_000, block) }

    companion object {
        val NOW: Instant = Instant.parse("2026-12-24T10:00:00.123456789Z")
        val alice = tokens("alice", 1)
        val bob = tokens("bob", 1)

        fun tokens(account: String, generation: Int) = SessionTokens(
            "access-$account-$generation",
            "refresh-$account-$generation",
            NOW,
            "session-$account",
            AppEnvironment.STAGING
        )
    }
}

/** Not a cipher, but nothing it seals can be read by eye, and it can fail or wait like one. */
internal class FakeCipher : ValueCipher {
    @Volatile var onEncrypt: () -> Unit = {}

    @Volatile var onDecrypt: () -> Unit = {}
    val decryptions = AtomicInteger()

    override fun encrypt(plain: ByteArray, newKey: Boolean): ByteArray {
        onEncrypt()
        return flip(plain)
    }

    override fun decrypt(sealed: ByteArray): ByteArray {
        decryptions.incrementAndGet()
        onDecrypt()
        return flip(sealed)
    }

    private fun flip(bytes: ByteArray) = ByteArray(bytes.size) { (bytes[it].toInt() xor MASK).toByte() }

    private companion object {
        const val MASK = 0x5A
    }
}

/** Holds a thread until the test opens it, so that two things overlap without a sleep. */
internal class Gate {
    private val arrived = CountDownLatch(1)
    private val opened = CountDownLatch(1)

    fun pass() {
        arrived.countDown()
        check(opened.await(WAIT_SECONDS, TimeUnit.SECONDS)) { "The test never opened the gate" }
    }

    fun awaitArrival() = assertTrue("Nobody came", arrived.await(WAIT_SECONDS, TimeUnit.SECONDS))

    fun open() = opened.countDown()
}
