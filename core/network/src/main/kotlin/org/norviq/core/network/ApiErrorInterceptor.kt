package org.norviq.core.network

import java.io.IOException
import java.net.HttpURLConnection.HTTP_NO_CONTENT
import java.net.HttpURLConnection.HTTP_OK
import java.net.HttpURLConnection.HTTP_RESET
import okhttp3.Interceptor
import okhttp3.Response
import org.norviq.core.model.ApiError
import org.norviq.core.model.ApiException
import org.norviq.core.model.parseApiError

private const val MAX_ERROR_BODY_BYTES = 256L * 1024

/** Turns every failure into an [ApiException], so callers have one kind of error to handle. */
internal class ApiErrorInterceptor : Interceptor {
    override fun intercept(chain: Interceptor.Chain): Response {
        val response = chain.answer()
        return when (response.code) {
            // Retrofit answers these with null before it asks the converter. A 200 with the same empty
            // body reaches it, and gives a decoding error where a value was due.
            HTTP_NO_CONTENT, HTTP_RESET -> response.newBuilder().code(HTTP_OK).build()

            else -> if (response.isSuccessful) response else throw response.toException()
        }
    }

    private fun Interceptor.Chain.answer(): Response = try {
        proceed(request())
    } catch (e: SessionException) {
        // It has its error already.
        throw e
    } catch (e: IOException) {
        // A cancelled call has not failed.
        throw if (call().isCanceled()) e else networkFailure(e)
    }

    private fun Response.toException(): ApiException = use {
        val body =
            try {
                peekBody(MAX_ERROR_BODY_BYTES).string()
            } catch (_: IOException) {
                // The status alone is worth more than a report that the body broke off.
                null
            }
        ApiException(parseApiError(code, body))
    }
}

/** The error for a call that got no complete answer. */
internal fun networkFailure(cause: IOException): ApiException =
    ApiException(ApiError.Network(cause.message ?: "No connection")).apply { initCause(cause) }
