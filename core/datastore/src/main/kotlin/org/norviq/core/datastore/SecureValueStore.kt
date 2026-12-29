package org.norviq.core.datastore

import androidx.datastore.core.CorruptionException
import androidx.datastore.core.DataStore
import androidx.datastore.core.DataStoreFactory
import androidx.datastore.core.Serializer
import androidx.datastore.core.handlers.ReplaceFileCorruptionHandler
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json

/** The file, below `Context.filesDir`, and what a log calls it. */
internal const val SECURITY_CODE_FILE = "security_code.bin"

/**
 * Small values that nobody may read on disk, each sealed by itself. Today that is one: the salted hash of the security
 * code.
 *
 * - A value that can never be opened again counts as none, and is deleted. A damaged file starts again empty.
 * - After any other failure, of the Keystore or of the disk, nobody knows whether there is a value. The file stays as
 *   it is, and the next [get] tries again.
 * - The first value in an empty file gets a new key. So [remove] and then [set] is always a way out, even if the old
 *   key is broken in a way that looks as if it might pass.
 */
interface SecureValueStore {
    /**
     * Null if nothing is saved under [key], or it can never be opened again.
     *
     * @throws IOException if it cannot be read or opened this time. A caller has to take that as "there may be a code":
     * it keeps the lock up and lets the user try again. No message has the value or anything of the key in it.
     */
    suspend fun get(key: String): String?

    /** @throws IOException if the value could not be sealed or saved. Then the one before is still there. */
    suspend fun set(key: String, value: String)

    /**
     * Needs no Keystore, so it also removes what cannot be opened.
     *
     * @throws IOException if the change could not be saved.
     */
    suspend fun remove(key: String)
}

internal class SealedValueStore(
    private val file: DataStore<Map<String, ByteArray>>,
    private val cipher: ValueCipher,
    /** For work that blocks. */
    private val io: CoroutineDispatcher,
    /** Is told the class of an error, never its message, a key or a value. */
    private val log: (String) -> Unit
) : SecureValueStore {
    /** Or a value that is lost could be deleted when another has just taken its place. */
    private val lock = Mutex()

    override suspend fun get(key: String): String? = lock.withLock {
        file.saved()[key]?.let { open(key, it) }
    }

    override suspend fun set(key: String, value: String) = lock.withLock {
        val newKey = file.saved().isEmpty()
        val sealed = withContext(io) { passingFaults { cipher.encrypt(value.encodeToByteArray(), newKey) } }
        file.updateData { it + (key to sealed) }
        Unit
    }

    override suspend fun remove(key: String) = lock.withLock {
        file.updateData { it - key }
        Unit
    }

    /** Null if [sealed] is lost for good. */
    private suspend fun open(key: String, sealed: ByteArray): String? = withContext(io) {
        try {
            passingFaults { cipher.decrypt(sealed) }.decodeToString()
        } catch (e: UnreadableValueException) {
            log("Lost value dropped: ${(e.cause ?: e).javaClass.name}")
            delete(key)
            null
        }
    }

    /** Runs [block], and turns whatever the Keystore throws for a fault that may pass into an [IOException]. */
    @Suppress("TooGenericExceptionCaught")
    private fun <T> passingFaults(block: () -> T): T = try {
        block()
    } catch (e: UnreadableValueException) {
        throw e
    } catch (e: Exception) {
        throw KeystoreFault(e)
    }

    private suspend fun delete(key: String) {
        try {
            file.updateData { it - key }
        } catch (_: IOException) {
            // It is as unreadable the next time.
        }
    }
}

/** The class of a [fault] and where it happened, but not its message, which nobody has checked for secrets. */
private class KeystoreFault(fault: Exception) : IOException("Keystore failed: ${fault.javaClass.name}") {
    init {
        stackTrace = fault.stackTrace
    }
}

/** The file of a [SealedValueStore]. A damaged one is replaced: nothing in it can be opened any more. */
internal fun sealedValuesFile(
    scope: CoroutineScope,
    log: (String) -> Unit,
    produceFile: () -> File
): DataStore<Map<String, ByteArray>> = DataStoreFactory.create(
    serializer = SealedValues,
    corruptionHandler =
        ReplaceFileCorruptionHandler {
            log("$SECURITY_CODE_FILE damaged: ${it.javaClass.name}")
            emptyMap()
        },
    scope = scope,
    produceFile = produceFile
)

/** JSON, with the sealed bytes of each value under its key. */
internal object SealedValues : Serializer<Map<String, ByteArray>> {
    override val defaultValue = emptyMap<String, ByteArray>()

    override suspend fun readFrom(input: InputStream): Map<String, ByteArray> = try {
        Json.decodeFromString<Map<String, ByteArray>>(input.readBytes().decodeToString())
    } catch (_: SerializationException) {
        throw CorruptionException("Not a file of sealed values")
    }

    override suspend fun writeTo(t: Map<String, ByteArray>, output: OutputStream) =
        output.write(Json.encodeToString(t).encodeToByteArray())
}
