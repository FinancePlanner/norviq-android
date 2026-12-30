package org.norviq.core.network

import java.io.Closeable
import okhttp3.HttpUrl
import okhttp3.OkHttpClient
import org.norviq.core.common.AppEnvironment
import org.norviq.core.common.AppLanguage
import org.norviq.core.common.DefaultDispatcherProvider
import org.norviq.core.common.SystemNowProvider
import retrofit2.Retrofit

/**
 * The app's own HTTP client and Retrofit, put together by [NetworkModule], for the tests of a module that declares an
 * API. Only the addresses are the test's: [urlOf] says where the server of an environment is.
 */
class HttpStack(store: TokenStore, environments: EnvironmentProvider, urlOf: (AppEnvironment) -> HttpUrl) : Closeable {
    private val origins = ApiOrigins(urlOf)
    private val now = SystemNowProvider()
    private val headers = HeadersInterceptor(userAgentOf("1.0"), English)
    private val refreshClient = NetworkModule.refreshClient(headers)
    private val events = SessionEventBus()
    private val guard = SessionGuard(store, environments, origins, events)

    /** Where the client says that it has ended a session. */
    val sessionEvents: SessionEvents = events
    private val refresher =
        NetworkModule.tokenRefresher(store, origins, now, refreshClient, DefaultDispatcherProvider())
    private val client: OkHttpClient =
        NetworkModule.okHttpClient(
            headers = headers,
            auth = AuthInterceptor(guard, refresher, now) {},
            retry = NetworkModule.retryInterceptor(guard),
            guard = guard,
            refresher = refresher
        )

    val retrofit: Retrofit = NetworkModule.retrofit(client, NetworkModule.json(), environments, origins, store)

    /** Ends the threads, which would otherwise stay for a minute after each test. */
    override fun close() = listOf(client, refreshClient).forEach {
        it.dispatcher.cancelAll()
        it.dispatcher.executorService.shutdown()
        it.connectionPool.evictAll()
    }

    private object English : LanguageProvider {
        override fun current() = AppLanguage.ENGLISH
    }
}
