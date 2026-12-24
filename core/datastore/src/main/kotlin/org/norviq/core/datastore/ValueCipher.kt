package org.norviq.core.datastore

/** Seals values that nobody may read on disk. Both functions can take a while, so not on the main thread. */
interface ValueCipher {
    fun encrypt(plain: ByteArray): ByteArray

    /**
     * The value that [encrypt] sealed.
     *
     * @throws UnreadableValueException if [sealed] can never be opened again. After any other exception it may
     * open the next time.
     */
    fun decrypt(sealed: ByteArray): ByteArray
}

/** A sealed value is lost for good: its key is gone, or it was damaged. */
class UnreadableValueException(cause: Throwable? = null) : Exception("The value can never be read again", cause)
