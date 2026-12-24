package org.norviq.core.network

import java.io.InterruptedIOException
import java.net.HttpURLConnection.HTTP_BAD_GATEWAY
import java.net.HttpURLConnection.HTTP_GATEWAY_TIMEOUT
import java.net.HttpURLConnection.HTTP_UNAVAILABLE
import java.net.ProtocolException
import kotlin.random.Random
import okhttp3.Interceptor
import okhttp3.Response
import org.norviq.core.model.ApiError
import org.norviq.core.model.ApiException

private const val MAX_ATTEMPTS = 3
private const val FIRST_PAUSE_MILLIS = 800L
private const val JITTER_FRACTION = 0.2

private val RETRIED_METHODS = setOf("GET", "HEAD")
private val RETRIED_STATUSES = setOf(HTTP_BAD_GATEWAY, HTTP_UNAVAILABLE, HTTP_GATEWAY_TIMEOUT)

/**
 * Tries a GET or HEAD up to three times when the network or a gateway fails it. Nothing else is ever
 * sent twice: the first attempt may have worked.
 */
internal class RetryInterceptor(private val guard: SessionGuard, private val sleep: (Long) -> Unit = ::pause) :
    Interceptor {
    override fun intercept(chain: Interceptor.Chain): Response {
        var request = chain.request()
        var pause = FIRST_PAUSE_MILLIS
        repeat(if (request.method in RETRIED_METHODS) MAX_ATTEMPTS - 1 else 0) {
            try {
                return chain.proceed(request)
            } catch (e: ApiException) {
                if (!e.mayPass) throw e
            }
            // A call cancelled by now goes no further than OkHttp, which refuses to send it.
            sleep(pause + (pause * JITTER_FRACTION * Random.nextDouble()).toLong())
            pause *= 2
            // The user may have signed out during the pause, or another call refreshed the token.
            request = blocking { guard.reauthorize(request) }
        }
        return chain.proceed(request)
    }

    /**
     * Whether trying again can help. It cannot after a redirect loop or a reply that is not HTTP, which are
     * [ProtocolException]s. A refresh that failed never gets here: it arrives as a [SessionException].
     */
    private val ApiException.mayPass: Boolean
        get() = when (val error = error) {
            is ApiError.Network -> cause !is ProtocolException
            is ApiError.Http -> error.status in RETRIED_STATUSES
            else -> false
        }
}

private fun pause(millis: Long) = try {
    Thread.sleep(millis)
} catch (e: InterruptedException) {
    Thread.currentThread().interrupt()
    throw InterruptedIOException("Interrupted").apply { initCause(e) }
}

/**
 * Network interceptor that hides `Retry-After` on a 503. OkHttp answers `Retry-After: 0` by sending the
 * request again at once, a POST too, and has no switch for it.
 */
internal class InstantResendBlocker : Interceptor {
    override fun intercept(chain: Interceptor.Chain): Response {
        val response = chain.proceed(chain.request())
        return if (response.code == HTTP_UNAVAILABLE) {
            response.newBuilder().removeHeader("Retry-After").build()
        } else {
            response
        }
    }
}
