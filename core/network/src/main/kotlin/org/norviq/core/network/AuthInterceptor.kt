package org.norviq.core.network

import java.time.Duration
import okhttp3.Call
import okhttp3.Interceptor
import okhttp3.Request
import okhttp3.Response
import org.norviq.core.common.NowProvider
import org.norviq.core.model.ApiError
import org.norviq.core.model.ApiException

/** A token with this much time left or less is refreshed before the call, as on iOS. */
private val REFRESH_LEEWAY = Duration.ofSeconds(10)

/**
 * Puts the access token on calls to the current environment, refreshing it first when it is about to
 * expire. A call made while signed out goes without one, and the server answers.
 */
internal class AuthInterceptor(
    private val guard: SessionGuard,
    private val refresher: TokenRefresher,
    private val now: NowProvider,
    /** Told why the session could not be read or updated, which the error of the call leaves out. */
    private val onSessionFailure: (Throwable) -> Unit
) : Interceptor {
    override fun intercept(chain: Interceptor.Chain): Response = try {
        send(chain)
    } catch (e: ApiException) {
        generateSequence<Throwable>(e) { it.cause }.firstOrNull { it is SessionFailure }?.let(onSessionFailure)
        throw e
    }

    private fun send(chain: Interceptor.Chain): Response {
        val request = chain.request()
        guard.requireCallFactory(request)
        if (request.isMarked<NoAuth>()) return chain.proceed(request)
        val authorized = blocking(chain.call()) { authorize(request, chain.call()) }
        return try {
            chain.proceed(authorized)
        } catch (e: SessionException) {
            // From the authenticator, wrapped to get past the retries.
            throw e.error
        }
    }

    private suspend fun authorize(request: Request, call: Call): Request {
        val tokens = guard.tokensForNew(request) ?: return request
        val best = if (tokens.expiresWithin(REFRESH_LEEWAY, now.now())) refreshed(tokens) else tokens
        return guard.authorize(request, best, CallSession(tokens.sessionId, call, refreshed = best !== tokens))
    }

    /** Newer tokens, or [tokens] if there are none to be had and they still work. */
    private suspend fun refreshed(tokens: SessionTokens): SessionTokens {
        val outcome = refresher.refresh(tokens)
        return when {
            outcome is RefreshOutcome.Refreshed -> outcome.tokens

            // A token that still works outlives a failed refresh: the call goes out, and its own 401 decides.
            outcome !is RefreshOutcome.SessionChanged && !tokens.expiresWithin(Duration.ZERO, now.now()) -> tokens

            else -> throw failureOf(outcome)
        }
    }

    /** The error for a call that has no token left to go out with. Ends the session if the server refused it. */
    private suspend fun failureOf(outcome: RefreshOutcome): ApiException = when (outcome) {
        is RefreshOutcome.Failed -> outcome.error

        is RefreshOutcome.Rejected -> {
            guard.end(outcome.refreshToken)
            ApiException(ApiError.Unauthorized("Session expired"))
        }

        is RefreshOutcome.Refreshed, RefreshOutcome.SessionChanged -> signedOut()
    }
}
