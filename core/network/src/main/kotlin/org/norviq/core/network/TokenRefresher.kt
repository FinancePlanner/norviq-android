package org.norviq.core.network

import java.io.IOException
import java.net.HttpURLConnection.HTTP_BAD_REQUEST
import java.net.HttpURLConnection.HTTP_UNAUTHORIZED
import java.time.Instant
import kotlin.coroutines.resumeWithException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.async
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

    /** No usable answer. The session may well be fine. */
    class Failed(val error: ApiError) : RefreshOutcome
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

    /** Replaces the tokens the caller has [seen], unless that has already happened. */
    suspend fun refresh(seen: SessionTokens): RefreshOutcome = mutex.withLock { outcomeFor(seen) }.await()

    private suspend fun outcomeFor(seen: SessionTokens): Deferred<RefreshOutcome> {
        // Before the store is read: a flight that is over by now has already stored its tokens. The other
        // way round, its tokens could land in between and the spent one be sent again.
        val running = flight?.takeUnless { it.outcome.isCompleted }
        val stored = store.read()
        return when {
            stored?.sessionId != seen.sessionId -> CompletableDeferred(RefreshOutcome.SessionChanged)
            stored.refreshToken != seen.refreshToken -> CompletableDeferred(RefreshOutcome.Refreshed(stored))
            running?.refreshToken == stored.refreshToken -> running.outcome
            else -> scope.async { send(stored) }.also { flight = Flight(stored.refreshToken, it) }
        }
    }

    private suspend fun send(tokens: SessionTokens): RefreshOutcome = try {
        val reply = calls.newCall(requestFor(tokens)).reply()
        when (reply.status) {
            in SUCCESS -> save(tokens, reply)

            HTTP_BAD_REQUEST, HTTP_UNAUTHORIZED -> RefreshOutcome.Rejected(tokens.refreshToken)

            // Without the body: nothing from an auth reply goes into an error message.
            else -> RefreshOutcome.Failed(parseApiError(reply.status, null))
        }
    } catch (e: IOException) {
        RefreshOutcome.Failed(networkFailure(e).error)
    }

    private suspend fun save(old: SessionTokens, reply: Reply): RefreshOutcome {
        val response = decode(reply.body) ?: return RefreshOutcome.Failed(ApiError.Decoding("Unreadable refresh reply"))
        val new =
            old.copy(
                accessToken = response.token,
                refreshToken = response.refreshToken,
                accessExpiresAt = reply.arrivedAt.plusSeconds(response.expiresIn.toLong())
            )
        return if (store.replace(
                old.refreshToken,
                new
            )
        ) {
            RefreshOutcome.Refreshed(new)
        } else {
            RefreshOutcome.SessionChanged
        }
    }

    /** Null if unreadable. The exception is dropped on purpose: its message quotes the body, tokens included. */
    private fun decode(body: String): AuthResponse? = try {
        NorviqJson
            .decodeBareOrEnvelope(serializer<AuthResponse>(), body)
            .takeIf { it.token.isNotBlank() && it.refreshToken.isNotBlank() }
    } catch (_: IllegalArgumentException) {
        null
    }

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

                override fun onResponse(call: Call, response: Response) {
                    val arrivedAt = now.now()
                    val reply =
                        try {
                            Result.success(response.use { Reply(it.code, it.body.string(), arrivedAt) })
                        } catch (e: IOException) {
                            Result.failure(e)
                        }
                    continuation.resumeWith(reply)
                }
            }
        )
    }

    private companion object {
        val SUCCESS = 200..299
    }
}
