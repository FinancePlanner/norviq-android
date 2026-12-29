package org.norviq.core.network

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.runBlocking
import org.norviq.core.datastore.ValueCipher

/** What a [ClientFixture] can keep its session in. */
internal enum class StoreKind {
    IN_MEMORY,

    /** The app's own store, on a file that an earlier process left behind. */
    ENCRYPTED
}

/** A [TokenStore] with hooks that run, or throw, at the moments that matter. */
internal class HookedTokenStore(create: (duringChange: () -> Unit) -> TokenStore) : TokenStore {
    /** Runs in the middle of a session start or end, at least once in each. */
    @Volatile var duringChange: () -> Unit = {}

    private val store = create { duringChange() }

    /** What a test sees without going through the hooks. */
    val current: SessionTokens? get() = runBlocking { store.read() }

    override val generation: Long get() = store.generation

    /** How many times the tokens were read, counted before [afterRead]. */
    val reads = MutableStateFlow(0)

    @Volatile var beforeRead: suspend () -> Unit = {}

    /** Runs between reading the tokens and handing them over. */
    @Volatile var afterRead: suspend () -> Unit = {}

    @Volatile var beforeReplace: suspend () -> Unit = {}

    @Volatile var beforeClearIf: suspend () -> Unit = {}

    override suspend fun read(): SessionTokens? {
        beforeRead()
        val read = store.read()
        reads.update { it + 1 }
        afterRead()
        return read
    }

    override suspend fun write(tokens: SessionTokens) = store.write(tokens)

    override suspend fun replace(expectedRefreshToken: String, tokens: SessionTokens): Boolean {
        beforeReplace()
        return store.replace(expectedRefreshToken, tokens)
    }

    override suspend fun clear() = store.clear()

    override suspend fun clearIf(expectedRefreshToken: String): Boolean {
        beforeClearIf()
        return store.clearIf(expectedRefreshToken)
    }
}

/** Not a cipher, but it can fail or wait like one. */
internal class FakeCipher : ValueCipher {
    @Volatile var onEncrypt: () -> Unit = {}

    @Volatile var onDecrypt: () -> Unit = {}

    override fun encrypt(plain: ByteArray, newKey: Boolean): ByteArray {
        onEncrypt()
        return plain.reversedArray()
    }

    override fun decrypt(sealed: ByteArray): ByteArray {
        onDecrypt()
        return sealed.reversedArray()
    }
}
