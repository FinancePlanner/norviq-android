package org.norviq.core.network

import java.io.IOException
import java.io.InterruptedIOException
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl
import okhttp3.Request
import org.norviq.core.model.ApiError
import org.norviq.core.model.ApiException

private const val AUTHORIZATION = "Authorization"

/**
 * The session a request started in, kept as its tag. [refreshed] is whether this request has already
 * been sent again with a token it refreshed.
 */
internal data class CallSession(val id: String, val refreshed: Boolean = false)

/** Decides which tokens a request may carry, and ends a session the server no longer accepts. */
@Singleton
internal class SessionGuard @Inject constructor(
    private val store: TokenStore,
    private val environments: EnvironmentProvider,
    private val origins: ApiOrigins,
    private val events: SessionEventBus
) {
    /**
     * The stored tokens if they may be sent to [url]: they belong to the current environment, and [url]
     * is on that environment's own origin. Null also when signed out.
     */
    suspend fun tokensFor(url: HttpUrl): SessionTokens? = store.read()?.takeIf {
        it.environment == environments.current() && url.hasOriginOf(origins.of(it.environment))
    }

    /** The stored tokens if [request] may carry them and they are still those of the session it started in. */
    suspend fun tokensFor(request: Request): SessionTokens? =
        tokensFor(request.url)?.takeIf { it.sessionId == request.callSession?.id }

    /**
     * [request] with the newest token of the session it started in; unchanged if it started in none.
     *
     * @throws ApiException Unauthorized if that session is over.
     */
    suspend fun reauthorize(request: Request): Request {
        val session = request.callSession ?: return request
        val tokens = tokensFor(request) ?: throw ApiException(ApiError.Unauthorized("Signed out"))
        return request.authorizedWith(tokens, session)
    }

    /**
     * Ends the session after the server refused it, and announces it. Does nothing if the store no
     * longer holds [refreshToken]: someone else ended or replaced the session first.
     */
    suspend fun end(refreshToken: String) {
        // Clearing without announcing would leave the app on a signed-in screen.
        withContext(NonCancellable) {
            if (store.clearIf(refreshToken)) events.emitInvalidated()
        }
    }
}

internal val Request.callSession: CallSession? get() = tag(CallSession::class.java)

/** Whether this request carries the access token of [tokens]. */
internal fun Request.carries(tokens: SessionTokens): Boolean = header(AUTHORIZATION) == tokens.authorization

internal val Request.isAuthorized: Boolean get() = header(AUTHORIZATION) != null

internal fun Request.authorizedWith(tokens: SessionTokens, session: CallSession): Request =
    newBuilder().header(AUTHORIZATION, tokens.authorization).tag(CallSession::class.java, session).build()

private val SessionTokens.authorization: String get() = "Bearer $accessToken"

/** A failure to check or refresh the session, as opposed to a failure of the call itself. */
internal class SessionException(val error: ApiException) : IOException(error.message, error)

/**
 * Runs session code from OkHttp's interceptors and authenticator, which must answer on their own thread.
 *
 * This cannot deadlock. The app's calls suspend, so the blocked thread is one of the main client's own,
 * and nothing it waits for needs one of those: the store brings its own threads, and a refresh runs on
 * the refresher's scope and the refresh client's dispatcher.
 *
 * @throws ApiException for every failure, one of the token store included.
 */
internal fun <T> blocking(block: suspend () -> T): T = try {
    runBlocking { block() }
} catch (e: InterruptedException) {
    Thread.currentThread().interrupt()
    throw networkFailure(InterruptedIOException("Interrupted").apply { initCause(e) })
} catch (e: IOException) {
    throw e as? ApiException ?: networkFailure(e)
}
