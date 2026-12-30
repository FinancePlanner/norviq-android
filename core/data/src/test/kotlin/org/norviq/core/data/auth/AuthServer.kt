package org.norviq.core.data.auth

import java.net.InetAddress
import java.time.Instant
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import mockwebserver3.RecordedRequest
import mockwebserver3.SocketEffect
import okhttp3.Request
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.rules.ExternalResource
import org.norviq.core.common.AppEnvironment
import org.norviq.core.common.AppEnvironment.STAGING
import org.norviq.core.model.ApiException
import org.norviq.core.network.EnvironmentProvider
import org.norviq.core.network.HttpStack
import org.norviq.core.network.SessionEvents
import org.norviq.core.network.SessionTokens
import org.norviq.core.network.TokenStore
import retrofit2.create

private const val WAIT_SECONDS = 30L

/**
 * [AuthRepositoryImpl] on the app's own HTTP client, with a server of ours in every environment. Somebody is signed in,
 * so that a call which sends the token, or touches the session, is caught. A test of what a call does to the session
 * brings its own [store].
 */
internal class AuthServer(private val store: () -> TokenStore = { SignedInStore }) : ExternalResource() {
    private lateinit var server: MockWebServer
    private lateinit var http: HttpStack
    lateinit var api: AuthApi
    lateinit var repository: AuthRepository
    lateinit var linking: AccountLinkingApi

    /** What the settings say. */
    @Volatile var environment = STAGING
    val environments = object : EnvironmentProvider {
        override fun current(): AppEnvironment = environment
    }

    val sessionEvents: SessionEvents get() = http.sessionEvents

    /** How many have arrived so far. */
    val requests: Int get() = server.requestCount

    override fun before() {
        server = MockWebServer().apply { start(InetAddress.getByName("127.0.0.1"), 0) }
        // By address: "localhost" is tried over IPv6 first, where another program may have the same port.
        http = HttpStack(store(), environments) { server.url("/").newBuilder().host("127.0.0.1").build() }
        api = http.retrofit.create()
        repository = AuthRepositoryImpl(api)
        linking = http.retrofit.create()
    }

    override fun after() {
        http.close()
        server.close()
    }

    /** What [call] sends, as OkHttp has it. The server's next answer is for it. */
    fun sentBy(call: suspend AuthRepository.() -> Any): Request {
        lateinit var sent: Request
        val calls = http.retrofit.callFactory()
        val listening = http.retrofit.newBuilder().callFactory { request ->
            calls.newCall(request).also {
                sent =
                    it.request()
            }
        }
        run { AuthRepositoryImpl(listening.build().create()).call() }
        return sent
    }

    /** The server's next answer. A call that comes before it waits. */
    fun answer(status: Int, body: String = "") = server.enqueue(MockResponse(code = status, body = body))

    /** The next call arrives, and the connection breaks. */
    fun disconnect() = server.enqueue(MockResponse.Builder().onResponseStart(SocketEffect.CloseSocket()).build())

    /** Waits for a request that nobody has asked for yet. */
    fun request(): RecordedRequest =
        checkNotNull(server.takeRequest(WAIT_SECONDS, TimeUnit.SECONDS)) { "No request arrived" }

    fun <T> run(call: suspend CoroutineScope.() -> T): T =
        runBlocking { withTimeout(TimeUnit.SECONDS.toMillis(2 * WAIT_SECONDS), call) }

    /** The failure of [call], which has to be of the one kind that callers handle, after a single request. */
    fun failureOf(call: suspend AuthRepository.() -> Any): ApiException {
        val before = server.requestCount
        val failure = assertThrows(ApiException::class.java) { run { repository.call() } }
        assertEquals("Requests", 1, server.requestCount - before)
        return failure
    }
}

/** Signed in, and stays so: no call in these tests changes the session. */
private object SignedInStore : TokenStore {
    override val generation: Long get() = 0

    override suspend fun read() = SessionTokens("A1", "R1", Instant.MAX, "session-1", STAGING)

    override suspend fun write(tokens: SessionTokens) = changed()

    override suspend fun replace(expectedRefreshToken: String, tokens: SessionTokens): Boolean = changed()

    override suspend fun clear() = changed()

    override suspend fun clearIf(expectedRefreshToken: String): Boolean = changed()

    private fun changed(): Nothing = throw AssertionError("The session was changed")
}
