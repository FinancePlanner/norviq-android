package org.norviq.core.network

import okhttp3.Call
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.Request
import org.norviq.core.common.AppEnvironment

/** Where each environment's API lives. Tests put a local server here. */
internal fun interface ApiOrigins {
    fun of(environment: AppEnvironment): HttpUrl
}

/** Same scheme, host and port. */
internal fun HttpUrl.hasOriginOf(other: HttpUrl): Boolean =
    scheme == other.scheme && host == other.host && port == other.port

/** The base URL Retrofit is built with. [EnvironmentCallFactory] replaces it, so nothing is ever sent there. */
internal val PLACEHOLDER_BASE_URL: HttpUrl = "https://api.invalid/".toHttpUrl()

internal val HttpUrl.isPlaceholder: Boolean get() = host == PLACEHOLDER_BASE_URL.host

/**
 * Fixes what a call belongs to when it is made: the environment it is sent to, and the session whose token it
 * may carry. OkHttp can keep a call waiting for long enough to sign out and in again.
 */
internal class EnvironmentCallFactory(
    private val calls: Call.Factory,
    private val environments: EnvironmentProvider,
    private val origins: ApiOrigins,
    private val store: TokenStore
) : Call.Factory {
    override fun newCall(request: Request): Call {
        val stamped = request.newBuilder().tag(CallStamp::class.java, CallStamp(store.generation))
        if (request.url.isPlaceholder) {
            val environment = environments.current()
            val origin = origins.of(environment)
            // For Response.environment().
            stamped.tag(AppEnvironment::class.java, environment)
            stamped.url(request.url.newBuilder().scheme(origin.scheme).host(origin.host).port(origin.port).build())
        }
        return calls.newCall(stamped.build())
    }
}
