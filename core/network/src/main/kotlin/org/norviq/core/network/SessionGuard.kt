package org.norviq.core.network

import java.io.IOException
import java.io.InterruptedIOException
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import okhttp3.Call
import okhttp3.HttpUrl
import okhttp3.Request
import org.norviq.core.common.AppEnvironment
import org.norviq.core.common.SafeToReport
import org.norviq.core.model.ApiError
import org.norviq.core.model.ApiException

private const val AUTHORIZATION = "Authorization"
private const val CANCEL_CHECK_MILLIS = 50L

/**
 * [TokenStore.generation] when a call was made. A call may only carry a token while the store is still there,
 * and one made in the middle of a change, at an odd [generation], never may.
 */
internal class CallStamp(val generation: Long)

/**
 * The session a [call] started in, kept as the tag of its requests. All its attempts share one of these, so
 * that [refreshed], whether the call has had its refresh, holds for the ones after a gateway error too.
 */
internal class CallSession(val id: String, val call: Call, @Volatile var refreshed: Boolean)

/** Decides which tokens a request may carry, and ends a session the server no longer accepts. */
@Singleton
internal class SessionGuard @Inject constructor(
    private val store: TokenStore,
    private val environments: EnvironmentProvider,
    private val origins: ApiOrigins,
    private val events: SessionEventBus
) {
    /**
     * The tokens for a call that is about to be sent for the first time. Null if it goes without one: the user
     * is signed out, or the tokens may not go to its URL.
     *
     * @throws ApiException Unauthorized if a session started or ended since the call was made.
     */
    suspend fun tokensForNew(request: Request): SessionTokens? {
        val stamp = request.tag(CallStamp::class.java) ?: return null
        val tokens = store.read()
        // Only now: an account that signs in after this check cannot be the one whose tokens were read.
        stamp.requireCurrent()
        return tokens?.takeIf { it.mayGoTo(request.url) }
    }

    /**
     * Refuses a call to the API that was not made by [EnvironmentCallFactory]. Nobody knows which session that one
     * belongs to, so it would quietly go out signed out, or to no host at all. An image from another host is fine.
     *
     * @throws ApiException Network, with a message that names the call factory.
     */
    fun requireCallFactory(request: Request) {
        if (request.tag(CallStamp::class.java) != null) return
        val url = request.url
        if (url.isPlaceholder || AppEnvironment.entries.any { url.hasOriginOf(origins.of(it)) }) {
            val rule = "A call to the API must be made by EnvironmentCallFactory: use Retrofit or DerivedCallFactories"
            throw ApiException(ApiError.Network(rule))
        }
    }

    /**
     * [request] with [tokens], which were stored for the session it was made in. Does not read the store, so a
     * store that fails cannot stop a call that has a good token.
     *
     * @throws ApiException Unauthorized if that session is over, or the environment has changed.
     */
    fun authorize(request: Request, tokens: SessionTokens, session: CallSession): Request {
        request.tag(CallStamp::class.java)?.requireCurrent()
        if (!tokens.mayGoTo(request.url)) throw signedOut()
        return request.authorizedWith(tokens, session)
    }

    /** The stored tokens if [request] may carry them and they are still those of the session it started in. */
    suspend fun tokensFor(request: Request): SessionTokens? =
        store.read()?.takeIf { it.mayGoTo(request.url) && it.sessionId == request.callSession?.id }

    /**
     * [request] with the newest token of the session it started in; unchanged if it started in none.
     *
     * @throws ApiException Unauthorized if that session is over.
     */
    suspend fun reauthorize(request: Request): Request {
        val session = request.callSession ?: return request
        val tokens = tokensFor(request) ?: throw signedOut()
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

    private fun CallStamp.requireCurrent() {
        if (generation % 2 != 0L || generation != store.generation) throw signedOut()
    }

    /** Whether these tokens belong to the current environment, and [url] is on that environment's own origin. */
    private fun SessionTokens.mayGoTo(url: HttpUrl): Boolean =
        environment == environments.current() && url.hasOriginOf(origins.of(environment))
}

/** The session this call was made in is over. Clears nothing and announces nothing. */
internal fun signedOut(): ApiException = ApiException(ApiError.Unauthorized("Signed out"))

internal val Request.callSession: CallSession? get() = tag(CallSession::class.java)

/** Whether this request carries the access token of [tokens]. */
internal fun Request.carries(tokens: SessionTokens): Boolean = header(AUTHORIZATION) == tokens.authorization

internal val Request.isAuthorized: Boolean get() = header(AUTHORIZATION) != null

internal fun Request.authorizedWith(tokens: SessionTokens, session: CallSession): Request =
    newBuilder().header(AUTHORIZATION, tokens.authorization).tag(CallSession::class.java, session).build()

private val SessionTokens.authorization: String get() = "Bearer $accessToken"

/** A failure to check or refresh the session, as opposed to a failure of the call itself. */
internal class SessionException(val error: ApiException) :
    IOException(error.message, error),
    SafeToReport by error

/** What is left of [failure] in the error for it: its class and where it happened. */
internal class SessionFailure(failure: Exception) : IOException(failure.javaClass.name) {
    init {
        stackTrace = failure.stackTrace
    }
}

/**
 * The error for session code that failed, whatever threw: the store, the clock, or a token that does not fit a
 * header. It says what was thrown and where, but leaves the message out, because that can quote a token.
 */
internal fun sessionFailure(failure: Exception): ApiException {
    val cause = SessionFailure(failure)
    return ApiException(ApiError.Network("Could not read or update the session")).apply { initCause(cause) }
}

/**
 * Runs session code from OkHttp's interceptors and authenticator, which must answer on their own thread.
 *
 * This cannot deadlock. The app's calls suspend, so the blocked thread is one of the main client's own,
 * and nothing it waits for needs one of those: the store brings its own threads, and a refresh runs on
 * the refresher's scope and the refresh client's dispatcher.
 *
 * It stops waiting when [call] is cancelled, which frees one of the five places a host has. OkHttp only sets
 * a flag then, so this has to look. A refresh it waited for goes on without it.
 *
 * @throws ApiException for every [Exception]. OkHttp passes on an [IOException]; any other ends the app.
 * @throws IOException if [call] was cancelled, as OkHttp does itself.
 */
@Suppress("TooGenericExceptionCaught")
internal fun <T> blocking(call: Call, block: suspend () -> T): T = try {
    runBlocking {
        val watch =
            launch {
                while (!call.isCanceled()) delay(CANCEL_CHECK_MILLIS)
                this@runBlocking.cancel()
            }
        block().also { watch.cancel() }
    }
} catch (e: InterruptedException) {
    Thread.currentThread().interrupt()
    throw networkFailure(InterruptedIOException("Interrupted").apply { initCause(e) })
} catch (e: Exception) {
    throw if (call.isCanceled()) IOException("Canceled") else e as? ApiException ?: sessionFailure(e)
}
