package org.norviq.core.network

import java.time.Instant
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlinx.serialization.Serializable
import okhttp3.OkHttpClient
import org.junit.Assert.assertThrows
import org.junit.rules.ExternalResource
import org.norviq.core.common.AppEnvironment
import org.norviq.core.common.AppLanguage
import org.norviq.core.common.DefaultDispatcherProvider
import org.norviq.core.common.NowProvider
import org.norviq.core.model.ApiError
import org.norviq.core.model.ApiException
import org.norviq.core.model.NorviqJson
import retrofit2.Retrofit
import retrofit2.http.Body
import retrofit2.http.DELETE
import retrofit2.http.GET
import retrofit2.http.POST
import retrofit2.http.Url

@Serializable
internal data class Item(val id: Int)

internal interface TestApi {
    @GET("v1/item")
    suspend fun item(): Item

    @GET("v1/item")
    fun itemCall(): retrofit2.Call<Item>

    @POST("v1/item")
    suspend fun create(@Body item: Item): Item

    @DELETE("v1/item")
    suspend fun delete()

    @NoAuth
    @GET("v1/item")
    suspend fun open(): Item

    @MfaCapable
    @GET("v1/item")
    suspend fun mfa(): Item

    @UnauthorizedIsAnswer
    @GET("v1/item")
    suspend fun link(): Item

    @GET
    suspend fun at(@Url url: String): Item
}

/**
 * The production wiring from [NetworkModule] against local servers: STAGING is [api], every other
 * environment is [other]. The session starts signed in to STAGING with A1 and R1.
 */
internal class ClientFixture : ExternalResource() {
    lateinit var api: FakeApi
    lateinit var other: FakeApi
    lateinit var store: InMemoryTokenStore
    lateinit var client: OkHttpClient
    private lateinit var refreshClient: OkHttpClient
    lateinit var retrofit: Retrofit
    lateinit var derivedCalls: DerivedCallFactories
    lateinit var service: TestApi
    lateinit var guard: SessionGuard
    lateinit var refresher: TokenRefresher
    val dispatchers = DefaultDispatcherProvider()

    @Volatile var environment = AppEnvironment.STAGING

    @Volatile var time: Instant = NOW

    /** Runs each time the client asks for the time. */
    @Volatile var onClock: () -> Unit = {}
    val pauses = CopyOnWriteArrayList<Long>()

    /** Runs in place of each wait between two attempts. */
    @Volatile var onPause: suspend () -> Unit = {}
    private val invalidated = AtomicInteger()
    private lateinit var collector: CoroutineScope

    /** Forced sign-outs announced so far. */
    val invalidations: Int get() = invalidated.get()

    override fun before() {
        api = FakeApi().also { it.start() }
        other = FakeApi().also { it.start() }
        store = InMemoryTokenStore(tokens())
        // A repeated test runs on the same fixture.
        environment = AppEnvironment.STAGING
        time = NOW
        onClock = {}
        onPause = {}
        invalidated.set(0)
        pauses.clear()

        val events = SessionEventBus()
        // Unconfined, so that an emission is counted before the call that caused it returns.
        @Suppress("InjectDispatcher")
        collector = CoroutineScope(Dispatchers.Unconfined)
        collector.launch { events.invalidated.collect { invalidated.incrementAndGet() } }

        val environments =
            object : EnvironmentProvider {
                override fun current() = environment
            }
        val languages =
            object : LanguageProvider {
                override fun current() = AppLanguage.PORTUGUESE_PT
            }
        val origins = ApiOrigins { (if (it == AppEnvironment.STAGING) api else other).url("/") }
        val now =
            NowProvider {
                onClock()
                time
            }
        val headers = HeadersInterceptor("Norviq-Android/1.0", languages)
        refreshClient = NetworkModule.refreshClient(headers)
        guard = SessionGuard(store, environments, origins, events)
        refresher = NetworkModule.tokenRefresher(
            store,
            origins,
            now,
            refreshClient,
            dispatchers
        )
        val retry = RetryInterceptor(guard) {
            pauses += it
            onPause()
        }
        client = NetworkModule.okHttpClient(headers, retry, guard, refresher, now)
        retrofit = NetworkModule.retrofit(client, NorviqJson, environments, origins, store)
        derivedCalls = DerivedCallFactories(client, environments, origins, store)
        service = retrofit.create(TestApi::class.java)
    }

    override fun after() {
        collector.cancel()
        // Idle threads live for a minute, and a repeated test would run out of them.
        listOf(client, refreshClient).forEach {
            it.dispatcher.cancelAll()
            it.dispatcher.executorService.shutdown()
            it.connectionPool.evictAll()
        }
        api.stop()
        other.stop()
    }

    /** Runs [call] on real threads and fails instead of hanging if something deadlocks. */
    fun <T> run(call: suspend CoroutineScope.() -> T): T =
        runBlocking(dispatchers.default) { withTimeout(2 * WAIT_SECONDS * 1_000, call) }

    /** The error of a [call] that must fail with an [ApiException]. */
    fun errorOf(call: suspend TestApi.() -> Any): ApiError = failureOf(call).error

    fun failureOf(call: suspend TestApi.() -> Any): ApiException =
        assertThrows(ApiException::class.java) { run { service.call() } }

    companion object {
        val NOW: Instant = Instant.parse("2026-12-24T10:00:00Z")

        fun tokens(
            generation: Int = 1,
            expiresAt: Instant? = NOW.plusSeconds(900),
            sessionId: String = "session-1",
            environment: AppEnvironment = AppEnvironment.STAGING
        ) = SessionTokens("A$generation", "R$generation", expiresAt, sessionId, environment)
    }
}
