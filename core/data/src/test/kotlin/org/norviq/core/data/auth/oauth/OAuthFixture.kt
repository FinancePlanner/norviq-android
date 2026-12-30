package org.norviq.core.data.auth.oauth

import android.net.Uri
import java.io.IOException
import java.time.Instant
import java.util.concurrent.CopyOnWriteArrayList
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import org.norviq.core.common.AppEnvironment.STAGING
import org.norviq.core.common.DefaultDispatcherProvider
import org.norviq.core.common.NowProvider
import org.norviq.core.data.auth.AuthServer
import org.norviq.core.data.auth.DataObservers
import org.norviq.core.data.security.AppLockManager
import org.norviq.core.data.security.FakePhone
import org.norviq.core.datastore.PendingOAuthFlow
import org.norviq.core.datastore.PendingOAuthFlow.Purpose
import org.norviq.core.datastore.PendingOAuthFlowStore
import org.norviq.core.datastore.SessionMonitor
import org.norviq.core.datastore.SessionState
import org.norviq.core.model.auth.OAuthProvider

internal const val FLOW = "ABCDEF00-3333-3333-3333-333333333333"
internal const val SCHEME = "org.norviq.app.debug"
internal const val CALLBACK = "$SCHEME://oauth/callback?code=abc&state=xyz"
internal const val AUTHORIZE = "https://accounts.example.com/authorize?state=xyz"
internal const val STARTED = """{"flowId":"$FLOW","authorizationURL":"$AUTHORIZE","expiresIn":600}"""
internal const val SIGNED_IN =
    """{"status":"authenticated","auth":{"token":"token-123","userId":"11111111-1111-1111-1111-111111111111",""" +
        """"expiresIn":604800,"refreshToken":"refresh-123","refreshExpiresIn":2592000,"username":"valid_user",""" +
        """"email":"user@example.com","dateOfBirth":"2006-01-01T00:00:00Z"}}"""
internal const val LINKED = """{"provider":"google","connected":true,"message":"Connected account linked."}"""

/** What no text may have in it. */
internal val SECRETS = listOf(FLOW, FLOW.lowercase(), AUTHORIZE, "code-123", "state-123")

/** Where the app works too, so that things happen at the same time. */
internal val otherThreads = DefaultDispatcherProvider().default

/** Outlives the process, as a file does. */
internal class FakeFlowStore : PendingOAuthFlowStore {
    @Volatile var flow: PendingOAuthFlow? = null

    /** Runs first in every call, and is told which. Can take long, or fail. */
    @Volatile var during: suspend (String) -> Unit = {}

    override suspend fun save(flow: PendingOAuthFlow) {
        during("save")
        this.flow = flow
    }

    override suspend fun load(): PendingOAuthFlow? {
        during("load")
        return flow
    }

    override suspend fun clear() {
        during("clear")
        flow = null
    }

    fun failOn(call: String) {
        during = { if (it == call) throw IOException("No space left for $FLOW") }
    }
}

internal class FakeBrowser : OAuthBrowser {
    val opened = CopyOnWriteArrayList<String>()

    /** What the user does there. */
    @Volatile var user: suspend () -> Uri = { Uri.parse(CALLBACK) }

    override suspend fun authenticate(url: String, expectedScheme: String): Uri {
        check(expectedScheme == SCHEME)
        opened += url
        return user()
    }
}

internal class FakeMonitor : SessionMonitor {
    override val state = MutableStateFlow<SessionState>(SessionState.SignedOut)
    override val visit: StateFlow<String> = MutableStateFlow("visit")
}

/** One process of the app. What is in [store] is there in the next one too. */
internal class OAuthProcess(
    server: AuthServer,
    val store: FakeFlowStore = FakeFlowStore(),
    scope: CoroutineScope = CoroutineScope(SupervisorJob() + otherThreads),
    lock: AppLockManager = FakePhone().start()
) {
    val log = CopyOnWriteArrayList<String>()
    val browser = FakeBrowser()
    val monitor = FakeMonitor()
    val time: Instant = Instant.ofEpochSecond(1_800_000_000)
    private val flows = PendingFlows(store, scope, log::add)

    /** As a sign-in and the app tell of the end of a session. */
    val observers = DataObservers(monitor, setOf(flows), log::add)
    val coordinator: OAuthCoordinator = OAuthCoordinatorImpl(
        server = OAuthServer(server.repository, server.linking, server.environments, "android-debug"),
        flows = flows,
        browser = browser,
        appLock = lock,
        now = NowProvider { time },
        scheme = SCHEME
    )

    /** What `SessionStarter` does about the observers. */
    fun startSession(sessionId: String) {
        observers.beforeStart()
        monitor.state.value = SessionState.SignedIn(sessionId)
        observers.afterStart(sessionId)
    }
}

internal fun callbackOf(provider: OAuthProvider): String =
    "${STAGING.apiBaseUrl}/v1/auth/oauth/${provider.wire}/callback"

internal fun flowOf(purpose: Purpose, fromQuestionnaire: Boolean = false, provider: OAuthProvider = OAuthProvider.X) =
    PendingOAuthFlow(FLOW, provider, callbackOf(provider), purpose, 1_799_999_970, fromQuestionnaire)
