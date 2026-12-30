package org.norviq.core.data.auth

import java.io.File
import java.time.Instant
import java.util.concurrent.CopyOnWriteArrayList
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import mockwebserver3.RecordedRequest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.norviq.core.common.AppEnvironment.STAGING
import org.norviq.core.common.DefaultDispatcherProvider
import org.norviq.core.data.auth.oauth.AUTHORIZE
import org.norviq.core.data.auth.oauth.LINKED
import org.norviq.core.data.auth.oauth.OAuthProcess
import org.norviq.core.data.auth.oauth.STARTED
import org.norviq.core.datastore.EncryptedTokenStore
import org.norviq.core.datastore.SessionState
import org.norviq.core.datastore.ValueCipher
import org.norviq.core.model.ApiException
import org.norviq.core.model.auth.OAuthLinkResponse
import org.norviq.core.model.auth.OAuthLinkedAccount
import org.norviq.core.model.auth.OAuthProvider
import org.norviq.core.model.auth.OAuthProvider.APPLE
import org.norviq.core.model.auth.OAuthProvider.GOOGLE
import org.norviq.core.model.auth.OAuthProvider.X
import org.norviq.core.network.SessionTokens
import org.robolectric.RobolectricTestRunner

/**
 * On the app's own HTTP client and its own store of the session, with the real coordinator and a browser of ours.
 * Robolectric is for `Uri`.
 */
@RunWith(RobolectricTestRunner::class)
class AccountLinkingRepositoryImplTest {
    @get:Rule(order = 0)
    val folder = TemporaryFolder()

    private val process = Job()
    private val store by lazy {
        val io = DefaultDispatcherProvider().io
        EncryptedTokenStore(File(folder.root, "session.bin"), Unsealed, CoroutineScope(process + io), io)
    }

    @get:Rule(order = 1)
    internal val server = AuthServer { store.also { runBlocking { it.write(SIGNED_IN) } } }
    private val app by lazy { OAuthProcess(server) }
    private val repository by lazy { AccountLinkingRepositoryImpl(server.linking, app.coordinator) }

    /** One for each time that the client has ended the session. */
    private val ended = CopyOnWriteArrayList<Unit>()

    /** Unconfined, so that it is told before the call goes on. */
    @Suppress("InjectDispatcher")
    @Before
    fun listen() {
        CoroutineScope(process + Dispatchers.Unconfined).launch {
            server.sessionEvents.invalidated.collect { ended += it }
        }
    }

    @After
    fun stop() = runBlocking { process.cancelAndJoin() }

    private fun session(): SessionTokens? = runBlocking { store.read() }

    private fun RecordedRequest.assertIs(method: String, path: String, token: String?) {
        assertEquals("$method $path", "${this.method} ${url.encodedPath}")
        assertEquals(path, token?.let { "Bearer $it" }, headers["Authorization"])
    }

    private fun connect() = server.run { repository.connect(GOOGLE) }

    private fun refused(call: () -> Any): String? = assertThrows(ApiException::class.java) { call() }.message

    @Test
    fun theAccountsAreThoseOfWhoIsSignedIn() {
        server.answer(200, ACCOUNTS)

        val accounts = server.run { repository.linkedAccounts() }

        val apple = OAuthLinkedAccount(
            provider = APPLE,
            connected = true,
            email = "a@b.com",
            emailVerified = true,
            connectedAt = Instant.parse("2026-01-01T00:00:00Z")
        )
        assertEquals(
            listOf(apple, OAuthLinkedAccount(GOOGLE, connected = false), OAuthLinkedAccount(X, connected = false)),
            accounts
        )
        server.request().assertIs("GET", "/v1/auth/oauth/identities", "A1")
    }

    @Test
    fun aProviderIsConnectedThroughTheBrowser() {
        OAuthProvider.entries.forEach { provider ->
            server.answer(200, STARTED)
            server.answer(200, LINKED)

            val linked = server.run { repository.connect(provider) }

            // The answer is what the server says, whoever was asked.
            assertEquals(OAuthLinkResponse(GOOGLE, connected = true, message = "Connected account linked."), linked)
            val link = "/v1/auth/oauth/${provider.wire}/link"
            server.request().assertIs("POST", "$link/start", "A1")
            server.request().assertIs("POST", "$link/exchange", "A1")
        }
        assertEquals(List(OAuthProvider.entries.size) { AUTHORIZE }, app.browser.opened)
    }

    /** A wrong state is a 401, which says nothing about the session once a new token has got the same answer. */
    @Test
    fun anExchangeThatIsRefusedTwiceLeavesTheUserSignedIn() {
        server.answer(200, STARTED)
        server.answer(401, MISMATCH)
        server.answer(200, REFRESHED)
        server.answer(401, MISMATCH)

        assertEquals("OAuth state mismatch", refused(::connect))

        assertEquals("No request but these", 4, server.requests)
        server.request().assertIs("POST", "/v1/auth/oauth/google/link/start", "A1")
        val first = server.request()
        first.assertIs("POST", "/v1/auth/oauth/google/link/exchange", "A1")
        server.request().assertIs("POST", "/v1/auth/refresh", null)
        val second = server.request()
        second.assertIs("POST", "/v1/auth/oauth/google/link/exchange", "A2")
        assertEquals(first.body?.utf8(), second.body?.utf8())
        assertEquals(emptyList<Unit>(), ended)
        assertEquals(SessionState.SignedIn(SIGNED_IN.sessionId), store.state.value)
        assertEquals("A2" to "R2", session()?.let { it.accessToken to it.refreshToken })
    }

    /** The list is an ordinary call. This also shows that the end of a session would be seen here. */
    @Test
    fun aListThatIsRefusedTwiceEndsTheSession() {
        server.answer(401, MISMATCH)
        server.answer(200, REFRESHED)
        server.answer(401, MISMATCH)

        refused { server.run { repository.linkedAccounts() } }

        assertEquals(listOf(Unit), ended)
        assertNull(session())
    }

    @Test
    fun theRefusalOfAnotherEmailIsSaidInTheWordsOfTheServer() {
        server.answer(200, STARTED)
        server.answer(409, """{"reason":"Provider email must match your account email"}""")

        assertEquals("Provider email must match your account email", refused(::connect))

        assertEquals(SIGNED_IN, session())
    }

    /** Nothing here is read from the file by another process. */
    private object Unsealed : ValueCipher {
        override fun encrypt(plain: ByteArray, newKey: Boolean): ByteArray = plain

        override fun decrypt(sealed: ByteArray): ByteArray = sealed
    }

    private companion object {
        val SIGNED_IN = SessionTokens("A1", "R1", Instant.parse("2100-01-01T00:00:00Z"), "session-1", STAGING)
        const val REFRESHED = """{"token":"A2","refreshToken":"R2","expiresIn":900}"""
        const val MISMATCH = """{"reason":"OAuth state mismatch"}"""
        const val ACCOUNTS =
            """{"accounts":[{"provider":"apple","connected":true,"email":"a@b.com","emailVerified":true,""" +
                """"connectedAt":"2026-01-01T00:00:00Z"},""" +
                """{"provider":"google","connected":false,"emailVerified":false},""" +
                """{"provider":"x","connected":false,"emailVerified":false}]}"""
    }
}
