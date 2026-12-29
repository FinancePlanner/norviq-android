package org.norviq.core.datastore

import androidx.datastore.core.DataStore
import androidx.datastore.core.DataStoreFactory
import java.io.File
import java.io.IOException
import java.util.UUID
import java.util.concurrent.atomic.AtomicLong
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalForInheritanceCoroutinesApi
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.FlowCollector
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.norviq.core.network.SessionTokens
import org.norviq.core.network.TokenStore

/** Beside the session file, so the same backup rules keep it on the phone. */
internal const val VISIT_FILE = "visit"

/**
 * Keeps the session in one sealed file, and opened in memory once it has been read.
 *
 * - All changes, and the first read, take turns on [lock]. Once loaded, [read] needs neither the lock nor the
 *   cipher.
 * - A session that can never be opened again counts as signed out. It is deleted during the first read, before
 *   anyone has seen a session, so [generation] stays as it is. After any other failure the file stays, and the
 *   next [read] tries again.
 * - A session that starts while none is saved gets a key of its own. So signing out is always a way back in, even
 *   if the old key is broken in a way that looks as if it might pass. While one is saved, its key stays.
 * - A change that is cancelled before it is written has not happened. Later than that it is finished, and
 *   returns as if it had not been cancelled.
 * - A sign-in ends the visit to the signed-out screens. The next one is saved before the session is, so no process
 *   can find the session with the visit before it. A sign-in that has not happened leaves [visit] as it is. The file
 *   can have the next one by then, which the next process begins with.
 */
class EncryptedTokenStore internal constructor(
    private val file: DataStore<ByteArray>,
    private val visits: SavedVisit,
    private val cipher: ValueCipher,
    private val io: CoroutineDispatcher,
    private val log: (String) -> Unit = {}
) : TokenStore,
    SessionMonitor {
    /**
     * There may be only one store for a [file] until [scope] is cancelled. [io] is for work that blocks. [log] is told
     * when a lost session is dropped, and the class of the error, never its message.
     */
    constructor(
        file: File,
        cipher: ValueCipher,
        scope: CoroutineScope,
        io: CoroutineDispatcher,
        log: (String) -> Unit = {}
    ) : this(
        DataStoreFactory.create(SealedBytes, scope = scope) { file },
        VisitFile(file.resolveSibling(VISIT_FILE), log),
        cipher,
        io,
        log
    )

    private class Loaded(val tokens: SessionTokens?)

    private data class Published(val state: SessionState, val visit: String)

    private val lock = Mutex()
    private val changes = AtomicLong()

    /** Null until the file has been read. */
    @Volatile private var loaded: Loaded? = null

    /** Both at once: in two steps, somebody could see the next visit while nobody seems to be signed in. */
    private val published = MutableStateFlow(Published(SessionState.Unknown, visit = ""))
    override val state: StateFlow<SessionState> = Part(published) { it.state }
    override val visit: StateFlow<String> = Part(published) { it.visit }

    override val generation: Long get() = changes.get()

    override suspend fun read(): SessionTokens? = (loaded ?: lock.withLock { load() }).tokens

    override suspend fun write(tokens: SessionTokens) = lock.withLock { change(tokens) }

    override suspend fun replace(expectedRefreshToken: String, tokens: SessionTokens): Boolean = lock.withLock {
        holds(expectedRefreshToken).also { if (it) save(tokens, newKey = false) }
    }

    override suspend fun clear() = lock.withLock { change(null) }

    override suspend fun clearIf(expectedRefreshToken: String): Boolean = lock.withLock {
        holds(expectedRefreshToken).also { if (it) change(null) }
    }

    // Everything from here on needs the lock.

    private suspend fun holds(refreshToken: String) = load().tokens?.refreshToken == refreshToken

    /** Starts or ends a session, in the steps [TokenStore.generation] asks for. */
    private suspend fun change(tokens: SessionTokens?) {
        changes.incrementAndGet()
        val visit: String
        try {
            if (tokens == null) {
                visit = published.value.visit.ifEmpty { withContext(io) { visits.current() } }
                save(null, newKey = false)
            } else {
                visit = newVisit()
                // The file itself has to say so: after a failed sign-out the session may still be in there.
                save(tokens, newKey = file.saved().isEmpty(), nextVisit = visit)
            }
        } finally {
            changes.incrementAndGet()
        }
        // Not before the second step: a call made by whoever is told now has to belong to the new session.
        published.value = Published(stateOf(tokens), visit)
    }

    private suspend fun save(tokens: SessionTokens?, newKey: Boolean, nextVisit: String? = null) {
        val sealed = if (tokens == null) NOBODY else withContext(io) { cipher.encrypt(tokens.toBytes(), newKey) }
        currentCoroutineContext().ensureActive()
        // DataStore finishes a write whose caller has been cancelled. Left to that, the file would change and
        // the memory would not.
        withContext(NonCancellable) {
            if (nextVisit != null) withContext(io) { visits.save(nextVisit) }
            file.updateData { sealed }
            loaded = Loaded(tokens)
        }
    }

    private suspend fun load(): Loaded {
        loaded?.let { return it }
        val sealed = file.saved()
        val tokens = if (sealed.isEmpty()) null else open(sealed)
        if (sealed.isNotEmpty() && tokens == null) delete()
        val visit = withContext(io) { visits.current() }
        return Loaded(tokens).also {
            loaded = it
            published.value = Published(stateOf(tokens), visit)
        }
    }

    /** Null if [sealed] is lost for good. */
    private suspend fun open(sealed: ByteArray): SessionTokens? = withContext(io) {
        try {
            sessionFrom(cipher.decrypt(sealed)).also { if (it == null) log("Lost session dropped: no session in it") }
        } catch (e: UnreadableValueException) {
            log("Lost session dropped: ${(e.cause ?: e).javaClass.name}")
            null
        }
    }

    private suspend fun delete() {
        try {
            file.updateData { NOBODY }
        } catch (_: IOException) {
            // It is as unreadable the next time, or the next sign-in replaces it.
        }
    }

    private companion object {
        val NOBODY = SealedBytes.defaultValue
    }
}

private fun stateOf(tokens: SessionTokens?): SessionState =
    if (tokens == null) SessionState.SignedOut else SessionState.SignedIn(tokens.sessionId)

private fun newVisit(): String = UUID.randomUUID().toString()

private fun SavedVisit.current(): String = read() ?: newVisit().also(::save)

/** One part of a [whole] that changes in one step. Whoever reads two parts finds the second no older than the first. */
@OptIn(ExperimentalForInheritanceCoroutinesApi::class)
private class Part<T, R>(private val whole: StateFlow<T>, private val of: (T) -> R) : StateFlow<R> {
    override val value: R get() = of(whole.value)
    override val replayCache: List<R> get() = listOf(value)

    override suspend fun collect(collector: FlowCollector<R>): Nothing {
        whole.map(of).distinctUntilChanged().collect(collector)
        // Never reached: a state does not end.
        awaitCancellation()
    }
}

/**
 * What is in the file. Not `data`: when a new file cannot be moved into place, DataStore fails the write, but its own
 * cache already has the new bytes. An update always starts from the file.
 */
private suspend fun DataStore<ByteArray>.saved(): ByteArray = updateData { it }
