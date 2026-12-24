package org.norviq.core.network

import java.time.Duration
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
    private val now: NowProvider
) : Interceptor {
    override fun intercept(chain: Interceptor.Chain): Response {
        val request = chain.request()
        if (request.isMarked<NoAuth>()) return chain.proceed(request)
        val authorized = blocking { authorize(request) }
        return try {
            chain.proceed(authorized)
        } catch (e: SessionException) {
            // From the authenticator, wrapped to get past the retries.
            throw e.error
        }
    }

    private suspend fun authorize(request: Request): Request {
        val tokens = guard.tokensFor(request.url) ?: return request
        val authorized = request.authorizedWith(tokens, CallSession(tokens.sessionId))
        return if (tokens.expiresWithin(REFRESH_LEEWAY)) refreshedFirst(authorized, tokens) else authorized
    }

    private suspend fun refreshedFirst(request: Request, tokens: SessionTokens): Request {
        val outcome = refresher.refresh(tokens)
        // A token that still works outlives a failed refresh: the call goes out, and its own 401 decides.
        if (tokens.expiresWithin(Duration.ZERO)) {
            when (outcome) {
                is RefreshOutcome.Failed -> throw ApiException(outcome.error)

                is RefreshOutcome.Rejected -> {
                    guard.end(outcome.refreshToken)
                    throw ApiException(ApiError.Unauthorized("Session expired"))
                }

                RefreshOutcome.Refreshed, RefreshOutcome.SessionChanged -> Unit
            }
        }
        return guard.reauthorize(request)
    }

    private fun SessionTokens.expiresWithin(leeway: Duration): Boolean =
        accessExpiresAt != null && !accessExpiresAt.isAfter(now.now().plus(leeway))
}
