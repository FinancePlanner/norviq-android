package org.norviq.core.network

/**
 * Keeps the tokens of the signed-in session.
 *
 * [replace] and [clearIf] are one atomic step each, so a sign-out or another sign-in can never land
 * between their check and their write. Every method may be called from any thread. One that throws leaves
 * what [read] returns as it was; the API call that needed it fails, or goes on with the token it has.
 *
 * Cancelling the caller does not leave a change half done. Before the change is being written, nothing has
 * changed. After that it is finished, with everything [read] and [generation] show, and the method returns as if
 * it had not been cancelled.
 */
interface TokenStore {
    /**
     * Tells apart the sessions that calls are made in. Reading it returns at once and never throws, on any
     * thread and also before the store has loaded.
     *
     * It is even while nothing changes, and odd while a session starts or ends. [write], [clear], and a
     * [clearIf] that clears each add one before their change can be seen by [read], and one more when it can:
     *
     * 1. take the lock that serialises all four changes (a [clearIf] that does not match stops here);
     * 2. `generation` + 1;
     * 3. make the change;
     * 4. `generation` + 1, also when step 3 failed or was cancelled before it was written.
     *
     * So a call made at 1 or before, and one made after 4, have different numbers, and one made in between has
     * an odd number, which no call may use. The number never goes back while the process lives. It says nothing
     * across processes, so it need not be saved and may start at 0.
     *
     * [replace] never changes it, whatever it returns, and neither does loading the saved session when the app
     * starts: a call made before the store has loaded belongs to the session that turns out to be saved.
     */
    val generation: Long

    suspend fun read(): SessionTokens?

    /** Starts a session. Only sign-in calls this. */
    suspend fun write(tokens: SessionTokens)

    /** Stores refreshed [tokens] if the store still holds [expectedRefreshToken]; false if nothing was written. */
    suspend fun replace(expectedRefreshToken: String, tokens: SessionTokens): Boolean

    /** Ends the session. Only sign-out calls this. */
    suspend fun clear()

    /** Ends the session if the store still holds [expectedRefreshToken]; false if nothing was cleared. */
    suspend fun clearIf(expectedRefreshToken: String): Boolean
}
