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

/** Sends each call to the environment that is current when the call is made. */
internal class EnvironmentCallFactory(
    private val calls: Call.Factory,
    private val environments: EnvironmentProvider,
    private val origins: ApiOrigins
) : Call.Factory {
    override fun newCall(request: Request): Call {
        if (request.url.host != PLACEHOLDER_BASE_URL.host) return calls.newCall(request)
        val origin = origins.of(environments.current())
        val url = request.url.newBuilder().scheme(origin.scheme).host(origin.host).port(origin.port).build()
        return calls.newCall(request.newBuilder().url(url).build())
    }
}
