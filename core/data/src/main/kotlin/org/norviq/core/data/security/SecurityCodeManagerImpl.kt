package org.norviq.core.data.security

import java.io.IOException
import java.security.MessageDigest
import java.security.ProviderException
import java.security.SecureRandom
import java.util.Base64
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import org.norviq.core.data.auth.SessionLifecycleObserver
import org.norviq.core.data.security.SecurityCodeException.Kind
import org.norviq.core.datastore.SecureValueStore

/** The name that iOS saves it under as well. */
private const val KEY = "app_security_code_hash"
private const val CODE_LENGTH = 6
private const val SALT_BYTES = 32

/** What is saved, as on iOS. Not a data class, whose `toString` would print it. */
@Serializable
private class SavedCode(
    /** In Base64. */
    val salt: String,
    /** In hexadecimal digits, small letters. */
    val hash: String
)

internal class SecurityCodeManagerImpl(
    private val store: SecureValueStore,
    private val random: SecureRandom,
    /** For the end of a session. Has no handler for an exception, so none may get there: it would end the app. */
    private val scope: CoroutineScope,
    /** Told the class of an error at most, never a code or what is saved of it. */
    private val log: (String) -> Unit
) : SecurityCodeManager,
    SessionLifecycleObserver {
    /** Whoever asks first is served first, which [onDidInvalidate] counts on. */
    private val turn = Mutex()

    override suspend fun isEnabled(): Boolean = turn.withLock {
        try {
            saved() != null
        } catch (e: IOException) {
            log("Security code not read: ${e.javaClass.name}")
            true
        }
    }

    override suspend fun setCode(code: String) = turn.withLock { save(code) }

    override suspend fun verify(code: String): Boolean = turn.withLock { isRight(code) }

    override suspend fun changeCode(current: String, new: String) = turn.withLock {
        if (!isRight(current)) throw SecurityCodeException(Kind.VERIFICATION_FAILED)
        save(new)
    }

    override suspend fun removeCode(current: String) = turn.withLock {
        if (!isRight(current)) throw SecurityCodeException(Kind.VERIFICATION_FAILED)
        store.remove(KEY)
    }

    @Suppress("TooGenericExceptionCaught")
    override suspend fun forget() {
        try {
            turn.withLock { store.remove(KEY) }
        } catch (e: Exception) {
            // A cancellation is a failure like any other, unless it is this call that is cancelled.
            currentCoroutineContext().ensureActive()
            log("Security code not removed: ${e.javaClass.name}")
        }
    }

    /**
     * Does not wait until the code is gone, but has asked for its [turn] when it returns. That is why it starts
     * undispatched. So the next sign-in, which calls [forget] itself, comes after it, and every code that is set in the
     * new session comes after both. However slow the store is, a code never goes with the end of an earlier session.
     */
    override fun onDidInvalidate() {
        scope.launch(start = CoroutineStart.UNDISPATCHED) { forget() }
    }

    private suspend fun isRight(code: String): Boolean {
        requireSixDigits(code)
        val saved = saved() ?: throw SecurityCodeException(Kind.NOT_CONFIGURED)
        // Takes as long for a hash that is nearly right as for any other.
        return MessageDigest.isEqual(hash(code, saved.salt).encodeToByteArray(), saved.hash.encodeToByteArray())
    }

    private suspend fun save(code: String) {
        requireSixDigits(code)
        val salt = random.newSalt()
        store.set(KEY, Json.encodeToString(SavedCode(salt, hash(code, salt))))
    }

    /** Null if there is none. One that is damaged is lost, and counts as none. */
    private suspend fun saved(): SavedCode? = store.get(KEY)?.let {
        try {
            Json.decodeFromString<SavedCode>(it)
        } catch (_: IllegalArgumentException) {
            // The exception is dropped on purpose: its message quotes what is saved.
            log("Saved security code is damaged")
            null
        }
    }
}

/** iOS takes the digits of every script. No keyboard for digits types others than these. */
private fun requireSixDigits(code: String) {
    if (code.length != CODE_LENGTH || code.any { it !in '0'..'9' }) throw SecurityCodeException(Kind.INVALID_CODE)
}

private fun SecureRandom.newSalt(): String {
    val bytes = ByteArray(SALT_BYTES)
    try {
        nextBytes(bytes)
    } catch (_: ProviderException) {
        throw SecurityCodeException(Kind.RANDOM_GENERATION_FAILED)
    }
    return Base64.getEncoder().encodeToString(bytes)
}

private fun hash(code: String, salt: String): String =
    MessageDigest.getInstance("SHA-256").digest("$salt:$code".encodeToByteArray()).toHexString()
