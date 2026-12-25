package org.norviq.core.datastore

/** Seals values that nobody may read on disk. Both functions can take a while, so not on the main thread. */
interface ValueCipher {
    /**
     * [plain], sealed with the key there is, or with one made for it.
     *
     * With [newKey], a new key takes the place of the old one, which is not even looked at: it may be broken in a
     * way that never passes. Nothing sealed with the old one can be opened after that.
     */
    fun encrypt(plain: ByteArray, newKey: Boolean): ByteArray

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
