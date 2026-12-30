package org.norviq.core.network

import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import org.norviq.core.datastore.ValueCipher

/** What a [ClientFixture] can keep its session in. */
internal enum class StoreKind {
    IN_MEMORY,

    /** The app's own store, on a file that an earlier process left behind. */
    ENCRYPTED
}

/** What a test does in the middle of a session start or end, if it does anything. */
internal class ChangeHook : () -> Unit {
    @Volatile var action: (() -> Unit)? = null

    override fun invoke() {
        action?.invoke()
    }
}

/** A [TokenStore] with hooks that run, or throw, at the moments that matter. */
internal class HookedTokenStore(create: (duringChange: ChangeHook) -> TokenStore) : TokenStore {
    private val changeHook = ChangeHook()

    /**
     * Runs in the middle of a session start or end, at least once in each that succeeds. One that fails or is cancelled
     * may never get that far. While this is set, a change cannot be cancelled: see [ChangedOn].
     */
    var duringChange: (() -> Unit)? by changeHook::action

    private val store = create(changeHook)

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

/**
 * [store], whose sessions start and end on [dispatcher], whoever asks for it, as long as [hook] has something to do.
 * Without that this is [store] as it is, whose changes can be cancelled like those of the app.
 */
internal class ChangedOn(
    private val dispatcher: CoroutineDispatcher,
    private val hook: ChangeHook,
    private val store: TokenStore
) : TokenStore by store {
    override suspend fun write(tokens: SessionTokens) = change { write(tokens) }

    override suspend fun clear() = change { clear() }

    override suspend fun clearIf(expectedRefreshToken: String): Boolean = change { clearIf(expectedRefreshToken) }

    /** On its way back from another dispatcher, a cancelled caller would throw after the change was made. */
    private suspend fun <T> change(block: suspend TokenStore.() -> T): T = if (hook.action == null) {
        store.block()
    } else {
        withContext(NonCancellable) { withContext(dispatcher) { store.block() } }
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
