package org.norviq.core.datastore

import androidx.datastore.core.DataStore
import java.io.File
import java.util.concurrent.CopyOnWriteArrayList
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertTrue
import org.junit.rules.TemporaryFolder
import org.norviq.core.common.DefaultDispatcherProvider

/** One file, and the stores that one process after the other opens on it. */
internal class StoreFileFixture(private val name: String) : TemporaryFolder() {
    private val dispatchers = DefaultDispatcherProvider()
    private var process = Job()
    val io = dispatchers.io
    val log = CopyOnWriteArrayList<String>()
    lateinit var file: File

    override fun before() {
        super.before()
        file = File(root, name)
    }

    override fun after() {
        stop()
        super.after()
    }

    /** What [create] opens on [file], in a new process. */
    fun <T> open(create: (CoroutineScope, (String) -> Unit, () -> File) -> DataStore<T>): DataStore<T> {
        stop()
        process = Job()
        return create(CoroutineScope(process + io), log::add) { file }
    }

    fun openPreferences(name: String) = open { scope, log, file -> preferencesStore(name, scope, log, file) }

    private fun stop() = runBlocking { process.cancelAndJoin() }

    fun damage() = file.writeBytes(ByteArray(64) { -1 })

    /** Runs [block] with a directory where the file should be, which can be neither read nor replaced. */
    fun whileUnreadable(block: () -> Unit) {
        val unblock = blockFile()
        block()
        unblock()
    }

    /** Puts that directory there. What it returns puts the file back. */
    fun blockFile(): () -> Unit {
        val aside = File(root, "aside")
        assertTrue(file.renameTo(aside))
        assertTrue(File(file, "in-the-way").mkdirs())
        return {
            assertTrue(file.deleteRecursively())
            assertTrue(aside.renameTo(file))
        }
    }

    fun <T> run(block: suspend CoroutineScope.() -> T): T =
        runBlocking(dispatchers.default) { withTimeout(2 * WAIT_SECONDS * 1_000, block) }
}
