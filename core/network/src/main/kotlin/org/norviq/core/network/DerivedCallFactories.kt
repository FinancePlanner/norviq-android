package org.norviq.core.network

import javax.inject.Inject
import okhttp3.Call
import okhttp3.OkHttpClient

/**
 * Makes call factories for calls the main client does not suit, such as streams that stay open for minutes.
 *
 * Their calls follow the same session rules: they carry the token, refresh it, and are refused once the session
 * they were made in is over. Give the factory to `Retrofit.newBuilder()`, or make requests for the host of the
 * injected `Retrofit.baseUrl()`, which is replaced by that of the current environment. The clients share one
 * dispatcher, so an open stream takes one of the five places OkHttp has for a host.
 */
class DerivedCallFactories @Inject internal constructor(
    private val client: OkHttpClient,
    private val environments: EnvironmentProvider,
    private val origins: ApiOrigins,
    private val store: TokenStore
) {
    /**
     * [configure] sets what differs from the main client.
     *
     * @throws IllegalArgumentException if it removes [AuthInterceptor] or replaces the authenticator.
     */
    fun create(configure: OkHttpClient.Builder.() -> Unit): Call.Factory {
        val derived = client.newBuilder().apply(configure).build()
        require(derived.interceptors.any { it is AuthInterceptor } && derived.authenticator === client.authenticator) {
            "A derived client must keep AuthInterceptor and the authenticator: they apply the session rules"
        }
        return EnvironmentCallFactory(derived, environments, origins, store)
    }
}
