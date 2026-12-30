package org.norviq.core.network

import java.io.File
import java.nio.file.Files
import java.time.Instant
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.atomic.AtomicInteger
import kotlin.coroutines.CoroutineContext
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancel
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlinx.serialization.Serializable
import okhttp3.Call
import okhttp3.OkHttpClient
import okhttp3.Request
import org.junit.Assert.assertThrows
import org.junit.rules.ExternalResource
import org.junit.runner.Description
import org.junit.runners.model.Statement
import org.norviq.core.common.AppEnvironment
import org.norviq.core.common.AppLanguage
import org.norviq.core.common.DefaultDispatcherProvider
import org.norviq.core.common.NowProvider
import org.norviq.core.datastore.EncryptedTokenStore
import org.norviq.core.model.ApiError
import org.norviq.core.model.ApiException
import org.norviq.core.model.NorviqJson
import retrofit2.Response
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

    @NoAuth
    @MfaCapable
    @POST("v1/auth/login")
    suspend fun login(@Body item: Item): Response<Item>

    @GET
    suspend fun at(@Url url: String): Item
}

/**
 * The production wiring from [NetworkModule] against local servers: STAGING is [api], every other
 * environment is [other]. The session starts signed in to STAGING with A1 and R1.
 *
 * Each test runs once on every one of the [stores].
 */
internal class ClientFixture(private vararg val stores: StoreKind = StoreKind.entries.toTypedArray()) :
    ExternalResource() {
    lateinit var api: FakeApi
    lateinit var other: FakeApi
    lateinit var store: HookedTokenStore
    private lateinit var kind: StoreKind
    private lateinit var directory: File
    private lateinit var process: Job

    /** Seals the session of an [StoreKind.ENCRYPTED] store. */
    lateinit var cipher: FakeCipher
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

    /** Failures of the session code, as a debug build logs them. */
    val loggedFailures = CopyOnWriteArrayList<Throwable>()

    /** Runs in place of each wait between two attempts. */
    @Volatile var onPause: suspend () -> Unit = {}
    private val invalidated = AtomicInteger()
    private lateinit var collector: CoroutineScope
    lateinit var events: SessionEventBus

    /** Forced sign-outs announced so far. */
    val invalidations: Int get() = invalidated.get()

    override fun apply(base: Statement, description: Description): Statement {
        val test = super.apply(base, description)
        return object : Statement() {
            @Suppress("TooGenericExceptionCaught")
            override fun evaluate() = stores.forEach {
                kind = it
                try {
                    test.evaluate()
                } catch (e: Throwable) {
                    throw AssertionError("With the $it store: ${e.message}", e)
                }
            }
        }
    }

    private fun openStore(): HookedTokenStore = when (kind) {
        StoreKind.IN_MEMORY -> HookedTokenStore { InMemoryTokenStore(tokens(), it) }
        StoreKind.ENCRYPTED -> HookedTokenStore(::encryptedStore)
    }

    /** Finds the session saved, as after a restart, and has not read it yet. */
    private fun encryptedStore(duringChange: ChangeHook): TokenStore {
        val file = File(directory, "session.bin")
        val io = dispatchers.io
        runBlocking {
            val earlier = Job()
            EncryptedTokenStore(file, cipher, CoroutineScope(earlier + io), io).write(tokens())
            earlier.cancelAndJoin()
        }
        lateinit var store: TokenStore

        class Hooked : CoroutineDispatcher() {
            override fun dispatch(context: CoroutineContext, block: Runnable) {
                if (store.generation % 2 != 0L) duringChange()
                io.dispatch(context, block)
            }
        }
        val hooked = Hooked()
        store = EncryptedTokenStore(file, cipher, CoroutineScope(process + hooked), hooked)
        // DataStore works on the dispatcher of its scope, and goes to that of the caller to ask what the file shall
        // have. If they are not the same one, every change that succeeds is handed over between its two steps. That is
        // certain only then: a thread of DataStore that is still awake after the last change takes the next one without
        // a dispatch. Only a test with a hook needs it.
        return ChangedOn(Hooked(), duringChange, store)
    }

    override fun before() {
        api = FakeApi().also { it.start() }
        other = FakeApi().also { it.start() }
        directory = Files.createTempDirectory("session").toFile()
        process = Job()
        cipher = FakeCipher()
        store = openStore()
        // A repeated test runs on the same fixture.
        environment = AppEnvironment.STAGING
        time = NOW
        onClock = {}
        onPause = {}
        invalidated.set(0)
        pauses.clear()
        loggedFailures.clear()

        events = SessionEventBus()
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
        val auth = AuthInterceptor(guard, refresher, now) { loggedFailures += it }
        client = NetworkModule.okHttpClient(headers, auth, retry, guard, refresher)
        retrofit = NetworkModule.retrofit(client, NorviqJson, environments, origins, store)
        derivedCalls = DerivedCallFactories(client, environments, origins, store)
        service = retrofit.create(TestApi::class.java)
    }

    override fun after() {
        collector.cancel()
        runBlocking { process.cancelAndJoin() }
        directory.deleteRecursively()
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

    /** A call to the API, made now. Retrofit makes the one behind a `retrofit2.Call` when that is executed. */
    fun rawCall(): Call = retrofit.callFactory().newCall(Request.Builder().url(api.url("/v1/item")).build())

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
