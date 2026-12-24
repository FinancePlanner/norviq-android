package org.norviq.core.network

/** A [TokenStore] whose [replace] and [clearIf] are atomic, as the contract asks. */
internal class InMemoryTokenStore(initial: SessionTokens? = null) : TokenStore {
    private var tokens = initial

    /** What a test sees without going through the contract. */
    val current: SessionTokens? get() = synchronized(this) { tokens }

    /** Runs between reading the tokens and handing them over; may throw, as a real store can. */
    @Volatile var afterRead: suspend () -> Unit = {}

    override suspend fun read(): SessionTokens? = current.also { afterRead() }

    override suspend fun write(tokens: SessionTokens) = synchronized(this) { this.tokens = tokens }

    override suspend fun replace(expectedRefreshToken: String, tokens: SessionTokens): Boolean = synchronized(this) {
        holds(expectedRefreshToken).also { if (it) this.tokens = tokens }
    }

    override suspend fun clear() = synchronized(this) { tokens = null }

    override suspend fun clearIf(expectedRefreshToken: String): Boolean = synchronized(this) {
        holds(expectedRefreshToken).also { if (it) tokens = null }
    }

    private fun holds(refreshToken: String) = tokens?.refreshToken == refreshToken
}
