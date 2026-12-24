package org.norviq.core.network

import java.net.InetAddress
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import mockwebserver3.Dispatcher
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import mockwebserver3.RecordedRequest
import mockwebserver3.SocketEffect
import okhttp3.HttpUrl
import org.junit.Assert.assertTrue

internal const val REFRESH_PATH = "/v1/auth/refresh"
internal const val WAIT_SECONDS = 10L
private val LOOPBACK = InetAddress.getByName("127.0.0.1")

/**
 * The API as the client sees it. Access tokens are A1, A2, ... and refresh tokens R1, R2, ...; as on
 * the real server a refresh token works once, so a second refresh with a spent one gets a 401.
 */
internal class FakeApi : Dispatcher() {
    private val server = MockWebServer().also { it.dispatcher = this }
    private val recorded = CopyOnWriteArrayList<RecordedRequest>()
    private var generation = 1

    /** The answer to a refresh; rotates the tokens by default. */
    @Volatile var onRefresh: (RecordedRequest) -> MockResponse = ::rotate

    /** The answer to any other call; by default it depends on the access token. */
    @Volatile var onCall: (RecordedRequest) -> MockResponse = ::answerByToken

    val refreshes: List<RecordedRequest> get() = recorded.filter { it.url.encodedPath == REFRESH_PATH }
    val calls: List<RecordedRequest> get() = recorded.filter { it.url.encodedPath != REFRESH_PATH }

    /** The Authorization header of every call, in order of arrival. */
    val authorizations: List<String?> get() = calls.map { it.headers["Authorization"] }

    override fun dispatch(request: RecordedRequest): MockResponse {
        recorded += request
        return if (request.url.encodedPath == REFRESH_PATH) onRefresh(request) else onCall(request)
    }

    fun start() = server.start(LOOPBACK, 0)

    fun stop() = server.close()

    /**
     * By IPv4 address. "localhost" is tried over IPv6 first, where the server does not listen but another
     * program on this machine may have the same port.
     */
    fun url(path: String): HttpUrl = server.url(path).newBuilder().host("127.0.0.1").build()

    fun rotate(request: RecordedRequest): MockResponse = synchronized(this) {
        if (request.body?.utf8() == """{"refreshToken":"R$generation"}""") {
            generation++
            tokensResponse("A$generation", "R$generation")
        } else {
            status(401, """{"error":true,"reason":"Invalid refresh token"}""")
        }
    }

    fun answerByToken(request: RecordedRequest): MockResponse {
        val valid = synchronized(this) { "Bearer A$generation" }
        return if (request.headers["Authorization"] == valid) item() else unauthorized()
    }

    /** Makes the current access token stop working without a refresh, as when it expires. */
    fun expireAccessToken() {
        onCall = { request ->
            if (request.headers["Authorization"] == "Bearer A1") unauthorized() else answerByToken(request)
        }
    }
}

internal fun status(code: Int, body: String = ""): MockResponse = MockResponse(code = code, body = body)

internal fun item(id: Int = 1): MockResponse = status(200, """{"id":$id}""")

internal fun unauthorized(): MockResponse = status(401, """{"error":true,"reason":"Token expired"}""")

internal fun tokensResponse(access: String, refresh: String): MockResponse =
    status(200, """{"token":"$access","refreshToken":"$refresh","expiresIn":900,"userId":"U","username":"u"}""")

/** Drops the connection once the request has arrived. */
internal fun disconnect(): MockResponse = MockResponse.Builder().onResponseStart(SocketEffect.CloseSocket()).build()

/** Holds a server answer until the test opens it, so that two things overlap without a sleep. */
internal class Gate(expected: Int = 1) {
    private val arrivals = CountDownLatch(expected)
    private val opened = CountDownLatch(1)
    private val seen = AtomicInteger()

    /** Called on the server thread. */
    fun pass() {
        seen.incrementAndGet()
        arrivals.countDown()
        check(opened.await(WAIT_SECONDS, TimeUnit.SECONDS)) { "The test never opened the gate" }
    }

    fun awaitArrival() {
        assertTrue("Only ${seen.get()} requests arrived", arrivals.await(WAIT_SECONDS, TimeUnit.SECONDS))
    }

    fun open() = opened.countDown()
}
