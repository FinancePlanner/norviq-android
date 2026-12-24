package org.norviq.core.network

import okhttp3.Authenticator
import okhttp3.Request
import okhttp3.Response
import okhttp3.Route
import org.norviq.core.model.ApiException

/**
 * Answers a 401: sends the call again with a newer token, refreshing if there is none yet, or ends the
 * session when a fresh token is refused as well. Returning null leaves the 401 to the caller.
 */
internal class TokenAuthenticator(private val guard: SessionGuard, private val refresher: TokenRefresher) :
    Authenticator {
    override fun authenticate(route: Route?, response: Response): Request? {
        val request = response.request
        // Without a token of ours this 401 says nothing about the session: the call was made signed out
        // or without auth, or OkHttp followed a redirect to another host and dropped the header.
        val session = request.callSession?.takeIf { request.isAuthorized } ?: return null
        return try {
            blocking(session.call) { retryOf(request, session) }
        } catch (e: ApiException) {
            throw SessionException(e)
        }
    }

    private suspend fun retryOf(request: Request, session: CallSession): Request? {
        val tokens = guard.tokensFor(request) ?: return null
        return when {
            !request.carries(tokens) -> request.authorizedWith(tokens, session)

            session.refreshed -> {
                if (!request.isMarked<UnauthorizedIsAnswer>()) guard.end(tokens.refreshToken)
                null
            }

            else -> refreshed(request, tokens, session)
        }
    }

    private suspend fun refreshed(request: Request, tokens: SessionTokens, session: CallSession): Request? =
        when (val outcome = refresher.refresh(tokens)) {
            is RefreshOutcome.Failed -> throw ApiException(outcome.error)

            is RefreshOutcome.Rejected -> {
                guard.end(outcome.refreshToken)
                null
            }

            // Read again: the session may have ended since the tokens were stored.
            is RefreshOutcome.Refreshed, RefreshOutcome.SessionChanged ->
                guard.tokensFor(request)?.let {
                    session.refreshed = true
                    request.authorizedWith(it, session)
                }
        }
}
