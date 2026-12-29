package org.norviq.core.network

import java.io.IOException
import java.net.HttpURLConnection.HTTP_BAD_REQUEST
import java.net.HttpURLConnection.HTTP_UNAUTHORIZED
import java.time.Duration
import java.time.Instant
import java.util.concurrent.ConcurrentHashMap
import kotlin.coroutines.resumeWithException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.async
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.serializer
import okhttp3.Call
import okhttp3.Callback
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import org.norviq.core.common.NowProvider
import org.norviq.core.model.ApiError
import org.norviq.core.model.ApiException
import org.norviq.core.model.NorviqJson
import org.norviq.core.model.decodeBareOrEnvelope
import org.norviq.core.model.parseApiError
import org.norviq.core.network.internal.AuthRefreshRequest
import org.norviq.core.network.internal.AuthResponse

/** How a refresh ended. The refresher itself never ends a session; that is up to the caller. */
internal sealed interface RefreshOutcome {
    /** The store holds [tokens], which are newer than the ones the caller had. */
    data class Refreshed(val tokens: SessionTokens) : RefreshOutcome

    /** The caller's session is over: signed out, or another account signed in. */
    data object SessionChanged : RefreshOutcome

    /** The server refused [refreshToken]. */
    class Rejected(val refreshToken: String) : RefreshOutcome

    /** No usable answer. The session may well be fine. [error] is for the caller to throw, cause included. */
    class Failed(val error: ApiException) : RefreshOutcome
}

/** Exchanges refresh tokens for new ones, one request at a time however many calls ask. */
internal class TokenRefresher(
    private val store: TokenStore,
    private val origins: ApiOrigins,
    private val now: NowProvider,
    /** The [RefreshClient]. */
    private val calls: Call.Factory,
    /** Outlives every caller: once a refresh is sent, the old token may be spent and the reply must be stored. */
    private val scope: CoroutineScope
) {
    private class Flight(val refreshToken: String, val outcome: Deferred<RefreshOutcome>)

    private class Reply(val status: Int, val body: String, val arrivedAt: Instant)

    private val mutex = Mutex()
    private var flight: Flight? = null

    /**
     * Tokens the server has issued and the store could not save yet, by the refresh token they replace. That one
     * is spent: sent again it would be refused, and the session ended. By token, because a refresh for a
     * session that is over can still be running next to one for the session after it.
     */
    private val unsaved = ConcurrentHashMap<String, SessionTokens>()

    /** Replaces the tokens the caller has [seen], unless that has already happened. Every failure is an outcome. */
    suspend fun refresh(seen: SessionTokens): RefreshOutcome {
        val outcome = attempt(seen)
        // Tokens can be saved so late that they have expired too. A 401 to them would end a good session.
        return if (outcome is RefreshOutcome.Refreshed && outcome.tokens.expiresWithin(Duration.ZERO, now.now())) {
            attempt(outcome.tokens)
        } else {
            outcome
        }
    }

    @Suppress("TooGenericExceptionCaught")
    private suspend fun attempt(seen: SessionTokens): RefreshOutcome = try {
        mutex.withLock { outcomeFor(seen) }.await()
    } catch (e: Exception) {
        // Unless it is this caller that was cancelled.
        currentCoroutineContext().ensureActive()
        RefreshOutcome.Failed(sessionFailure(e))
    }

    private suspend fun outcomeFor(seen: SessionTokens): Deferred<RefreshOutcome> {
        // Before the store is read: a flight that is over by now has already stored its tokens. The other
        // way round, its tokens could land in between and the spent one be sent again.
        val running = flight?.takeUnless { it.outcome.isCompleted }
        val stored = store.read()
        unsaved.keys.retainAll { it == stored?.refreshToken }
        return when {
            stored?.sessionId != seen.sessionId -> CompletableDeferred(RefreshOutcome.SessionChanged)
            stored.refreshToken != seen.refreshToken -> CompletableDeferred(RefreshOutcome.Refreshed(stored))
            running?.refreshToken == stored.refreshToken -> running.outcome
            else -> scope.async { renew(stored) }.also { flight = Flight(stored.refreshToken, it) }
        }
    }

    private suspend fun renew(stored: SessionTokens): RefreshOutcome =
        unsaved[stored.refreshToken]?.let { save(stored.refreshToken, it) } ?: send(stored)

    private suspend fun send(tokens: SessionTokens): RefreshOutcome {
        val reply =
            try {
                calls.newCall(requestFor(tokens)).reply()
            } catch (e: IOException) {
                return RefreshOutcome.Failed(networkFailure(e))
            }
        return when (reply.status) {
            in SUCCESS -> newTokens(tokens, reply)?.let { save(tokens.refreshToken, it) }
                ?: RefreshOutcome.Failed(ApiException(ApiError.Decoding("Unreadable refresh reply")))

            HTTP_BAD_REQUEST, HTTP_UNAUTHORIZED -> RefreshOutcome.Rejected(tokens.refreshToken)

            // Without the body: nothing from an auth reply goes into an error message.
            else -> RefreshOutcome.Failed(ApiException(parseApiError(reply.status, null)))
        }
    }

    /** If the store throws, [new] stays in [unsaved] and the next refresh starts here instead of at the server. */
    private suspend fun save(spent: String, new: SessionTokens): RefreshOutcome {
        unsaved[spent] = new
        val saved = store.replace(spent, new)
        unsaved.remove(spent)
        return if (saved) RefreshOutcome.Refreshed(new) else RefreshOutcome.SessionChanged
    }

    private fun newTokens(old: SessionTokens, reply: Reply): SessionTokens? = decode(reply.body)?.let {
        old.copy(
            accessToken = it.token,
            refreshToken = it.refreshToken,
            accessExpiresAt = reply.arrivedAt.plusSeconds(it.expiresIn.toLong())
        )
    }

    /**
     * Null if unreadable, or if a token does not fit a header. The exception is dropped on purpose: its message
     * quotes the body, tokens included.
     */
    private fun decode(body: String): AuthResponse? = try {
        NorviqJson
            .decodeBareOrEnvelope(serializer<AuthResponse>(), body)
            .takeIf { it.token.isToken() && it.refreshToken.isToken() }
    } catch (_: IllegalArgumentException) {
        null
    }

    /** Visible ASCII only. OkHttp throws on anything else in a header. */
    private fun String.isToken() = isNotEmpty() && all { it in '!'..'~' }

    private fun requestFor(tokens: SessionTokens): Request {
        val body = NorviqJson.encodeToString(AuthRefreshRequest(tokens.refreshToken))
        return Request
            .Builder()
            .url(origins.of(tokens.environment).newBuilder().encodedPath("/v1/auth/refresh").build())
            .post(body.toRequestBody("application/json".toMediaType()))
            .build()
    }

    /** Enqueued rather than executed, so that no thread of [scope] waits for the network. */
    private suspend fun Call.reply(): Reply = suspendCancellableCoroutine { continuation ->
        enqueue(
            object : Callback {
                override fun onFailure(call: Call, e: IOException) = continuation.resumeWithException(e)

                // Whatever is thrown goes to the waiting calls. OkHttp would not tell them: it counts this
                // callback as called, and they would wait for ever.
                override fun onResponse(call: Call, response: Response) = continuation.resumeWith(
                    runCatching {
                        response.use {
                            val arrivedAt = now.now()
                            Reply(it.code, it.body.string(), arrivedAt)
                        }
                    }
                )
            }
        )
    }

    private companion object {
        val SUCCESS = 200..299
    }
}
