package org.norviq.core.network

import android.content.Context
import android.util.Log
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import java.util.concurrent.TimeUnit
import javax.inject.Qualifier
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.serialization.json.Json
import okhttp3.ConnectionPool
import okhttp3.Dispatcher
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import org.norviq.core.common.BuildType
import org.norviq.core.common.DispatcherProvider
import org.norviq.core.common.NowProvider
import org.norviq.core.model.NorviqJson
import retrofit2.Retrofit

private const val CONNECT_TIMEOUT_SECONDS = 15L
private const val READ_TIMEOUT_SECONDS = 30L
private const val REFRESH_TIMEOUT_SECONDS = 45L

/** The [OkHttpClient] that sends the refresh call and nothing else. */
@Qualifier
internal annotation class RefreshClient

/**
 * The HTTP stack. Interceptors run in the order they are added:
 *
 * 1. [HeadersInterceptor], which every request needs.
 * 2. [AuthInterceptor], once per call, so a slow early refresh is not repeated by the retries.
 * 3. [RetryInterceptor], which sees the errors made by the next one.
 * 4. [ApiErrorInterceptor], around OkHttp's own redirects and [TokenAuthenticator].
 */
@Module
@InstallIn(SingletonComponent::class)
internal object NetworkModule {
    @Provides
    fun json(): Json = NorviqJson

    @Provides
    fun apiOrigins(): ApiOrigins = ApiOrigins { it.apiBaseUrl.toHttpUrl() }

    @Provides
    fun sessionEvents(bus: SessionEventBus): SessionEvents = bus

    @Provides
    fun headersInterceptor(@ApplicationContext context: Context, languages: LanguageProvider): HeadersInterceptor {
        val version = context.packageManager.getPackageInfo(context.packageName, 0).versionName
        return HeadersInterceptor("Norviq-Android/$version", languages)
    }

    @Provides
    fun authInterceptor(
        guard: SessionGuard,
        refresher: TokenRefresher,
        now: NowProvider,
        @BuildType buildType: String
    ): AuthInterceptor = AuthInterceptor(guard, refresher, now) {
        if (buildType == "debug") Log.w("Session", "Not read or updated", it)
    }

    @Provides
    fun retryInterceptor(guard: SessionGuard): RetryInterceptor = RetryInterceptor(guard)

    @Provides
    @Singleton
    fun tokenRefresher(
        store: TokenStore,
        origins: ApiOrigins,
        now: NowProvider,
        @RefreshClient client: OkHttpClient,
        dispatchers: DispatcherProvider
    ): TokenRefresher = TokenRefresher(
        store = store,
        origins = origins,
        now = now,
        calls = client,
        scope = CoroutineScope(SupervisorJob() + dispatchers.default)
    )

    @Provides
    @Singleton
    fun okHttpClient(
        headers: HeadersInterceptor,
        auth: AuthInterceptor,
        retry: RetryInterceptor,
        guard: SessionGuard,
        refresher: TokenRefresher
    ): OkHttpClient = OkHttpClient
        .Builder()
        .connectTimeout(CONNECT_TIMEOUT_SECONDS, TimeUnit.SECONDS)
        .readTimeout(READ_TIMEOUT_SECONDS, TimeUnit.SECONDS)
        // OkHttp would send a POST again on a lost connection. RetryInterceptor decides instead.
        .retryOnConnectionFailure(false)
        .addNetworkInterceptor(InstantResendBlocker())
        .addInterceptor(headers)
        .addInterceptor(auth)
        .addInterceptor(retry)
        .addInterceptor(ApiErrorInterceptor())
        .authenticator(TokenAuthenticator(guard, refresher))
        .build()

    @Provides
    @Singleton
    fun retrofit(
        client: OkHttpClient,
        json: Json,
        environments: EnvironmentProvider,
        origins: ApiOrigins,
        store: TokenStore
    ): Retrofit = Retrofit
        .Builder()
        .baseUrl(PLACEHOLDER_BASE_URL)
        .callFactory(EnvironmentCallFactory(client, environments, origins, store))
        .addConverterFactory(EnvelopeConverterFactory(json))
        .build()

    /**
     * The client for the refresh call alone. The calls that wait for a refresh fill the main client's five
     * places per host, so a refresh sent through its dispatcher would wait for them in turn.
     */
    @Provides
    @Singleton
    @RefreshClient
    fun refreshClient(headers: HeadersInterceptor): OkHttpClient = OkHttpClient
        .Builder()
        .dispatcher(Dispatcher())
        // Keeps no connection: minutes pass between refreshes, and one gone stale would fail the next.
        .connectionPool(ConnectionPool(0, 1, TimeUnit.SECONDS))
        .connectTimeout(CONNECT_TIMEOUT_SECONDS, TimeUnit.SECONDS)
        .readTimeout(READ_TIMEOUT_SECONDS, TimeUnit.SECONDS)
        // Each waiting call blocks a thread, so the whole exchange has a limit.
        .callTimeout(REFRESH_TIMEOUT_SECONDS, TimeUnit.SECONDS)
        // The refresh token goes to one host, once. Sent twice it is refused as spent, which ends the session.
        .followRedirects(false)
        .retryOnConnectionFailure(false)
        .addNetworkInterceptor(InstantResendBlocker())
        .addInterceptor(headers)
        .build()
}
