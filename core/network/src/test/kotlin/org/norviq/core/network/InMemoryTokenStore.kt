package org.norviq.core.network

import java.util.concurrent.atomic.AtomicLong
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update

/** A [TokenStore] that keeps its contract, with hooks that run, or throw, at the moments that matter. */
internal class InMemoryTokenStore(initial: SessionTokens? = null) : TokenStore {
    /** What a test sees without going through the contract. */
    @Volatile var current = initial
        private set

    private val changes = AtomicLong()

    override val generation: Long get() = changes.get()

    /** Runs twice in the middle of a session start or end: before it can be seen, and after. */
    @Volatile var duringChange: () -> Unit = {}

    /** How many times the tokens were read, counted before [afterRead]. */
    val reads = MutableStateFlow(0)

    @Volatile var beforeRead: suspend () -> Unit = {}

    /** Runs between reading the tokens and handing them over. */
    @Volatile var afterRead: suspend () -> Unit = {}

    @Volatile var beforeReplace: suspend () -> Unit = {}

    @Volatile var beforeClearIf: suspend () -> Unit = {}

    // Without the lock, so that a test can read in the middle of a change.
    override suspend fun read(): SessionTokens? {
        beforeRead()
        val read = current
        reads.update { it + 1 }
        afterRead()
        return read
    }

    override suspend fun write(tokens: SessionTokens) = synchronized(this) { change(tokens) }

    override suspend fun replace(expectedRefreshToken: String, tokens: SessionTokens): Boolean {
        beforeReplace()
        return synchronized(this) { holds(expectedRefreshToken).also { if (it) current = tokens } }
    }

    override suspend fun clear() = synchronized(this) { change(null) }

    override suspend fun clearIf(expectedRefreshToken: String): Boolean {
        beforeClearIf()
        return synchronized(this) { holds(expectedRefreshToken).also { if (it) change(null) } }
    }

    private fun change(tokens: SessionTokens?) {
        changes.incrementAndGet()
        duringChange()
        current = tokens
        duringChange()
        changes.incrementAndGet()
    }

    private fun holds(refreshToken: String) = current?.refreshToken == refreshToken
}
