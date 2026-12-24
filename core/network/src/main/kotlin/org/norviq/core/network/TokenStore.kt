package org.norviq.core.network

/**
 * Keeps the tokens of the signed-in session.
 *
 * [replace] and [clearIf] are one atomic step each, so a sign-out or another sign-in can never land
 * between their check and their write. Every method may be called from any thread and fails only with
 * an [java.io.IOException]: anything else thrown inside an OkHttp call takes the app down.
 */
interface TokenStore {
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
