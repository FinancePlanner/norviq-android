package org.norviq.core.network

import java.util.concurrent.atomic.AtomicLong

/** The simplest [TokenStore] that keeps its contract. */
internal class InMemoryTokenStore(
    @Volatile private var current: SessionTokens?,
    /** Runs twice in the middle of a session start or end: before it can be seen, and after. */
    private val duringChange: () -> Unit
) : TokenStore {
    private val changes = AtomicLong()

    override val generation: Long get() = changes.get()

    // Without the lock, so that a test can read in the middle of a change.
    override suspend fun read(): SessionTokens? = current

    override suspend fun write(tokens: SessionTokens) = synchronized(this) { change(tokens) }

    override suspend fun replace(expectedRefreshToken: String, tokens: SessionTokens): Boolean =
        synchronized(this) { holds(expectedRefreshToken).also { if (it) current = tokens } }

    override suspend fun clear() = synchronized(this) { change(null) }

    override suspend fun clearIf(expectedRefreshToken: String): Boolean =
        synchronized(this) { holds(expectedRefreshToken).also { if (it) change(null) } }

    private fun change(tokens: SessionTokens?) {
        changes.incrementAndGet()
        duringChange()
        current = tokens
        duringChange()
        changes.incrementAndGet()
    }

    private fun holds(refreshToken: String) = current?.refreshToken == refreshToken
}
