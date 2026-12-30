package org.norviq.app

import android.content.Context
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import dagger.Lazy
import dagger.hilt.android.EntryPointAccessors
import java.util.Base64
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalForInheritanceCoroutinesApi
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.FlowCollector
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.norviq.app.di.DebugDataGraph
import org.norviq.app.di.DebugGraph
import org.norviq.app.start.BeforeSignOut
import org.norviq.app.start.SessionAccess
import org.norviq.app.start.SessionNotices
import org.norviq.core.analytics.Analytics
import org.norviq.core.common.AppEnvironment
import org.norviq.core.common.AppLanguage
import org.norviq.core.common.Appearance
import org.norviq.core.common.DispatcherProvider
import org.norviq.core.data.auth.SessionEndStep
import org.norviq.core.datastore.AppSettings
import org.norviq.core.datastore.SessionMonitor
import org.norviq.core.datastore.SessionState
import org.norviq.core.datastore.SettingsRepository
import org.norviq.core.network.SessionEvents
import org.norviq.core.network.SessionTokens
import org.norviq.core.network.TokenStore

internal const val ALICE = "0f8fad5b-d9cb-469f-a165-70867728950e"
internal const val BOB = "7c9e6679-7425-40de-944b-e07fc1f90ae7"

internal fun sessionOf(userId: String?, sessionId: String = "session of $userId"): SessionTokens {
    val payload = if (userId == null) "{}" else """{"userId":"$userId"}"""
    val token = "h.${Base64.getUrlEncoder().withoutPadding().encodeToString(payload.encodeToByteArray())}.s"
    return SessionTokens(token, "refresh", null, sessionId, AppEnvironment.LOCAL)
}

/**
 * A store that publishes and announces in the order `EncryptedTokenStore` and `SessionGuard` do, the next visit and its
 * session in one step. As there, a read that does not come back holds up everybody else, and cannot be cancelled.
 */
internal class FakeSession(private var saved: SessionTokens? = null) :
    TokenStore,
    SessionMonitor,
    SessionEvents {
    private data class Published(val state: SessionState, val visit: String)

    private val published = MutableStateFlow(Published(SessionState.Unknown, visit = ""))
    override val state: StateFlow<SessionState> = Part(published) { it.state }
    override val visit: StateFlow<String> = Part(published) { it.visit }
    override val invalidated = MutableSharedFlow<Unit>(extraBufferCapacity = 8)
    override val generation = 0L
    private var visits = 0
    var reads = 0
    var readFailure: Exception? = null
    var clearFailure: Exception? = null
    var readMillis = 0L
    var clearMillis = 0L
    private var isLoaded = false
    private val lock = Mutex()

    override suspend fun read(): SessionTokens? = if (isLoaded) saved else lock.withLock { load() }

    private suspend fun load(): SessionTokens? {
        if (isLoaded) return saved
        reads++
        withContext(NonCancellable) { delay(readMillis) }
        readFailure?.let { throw it }
        return publish(saved)
    }

    private fun publish(tokens: SessionTokens?, startsSession: Boolean = false): SessionTokens? {
        isLoaded = true
        val next = if (startsSession || visit.value.isEmpty()) "visit ${++visits}" else visit.value
        saved = tokens
        val now = tokens?.let { SessionState.SignedIn(it.sessionId) } ?: SessionState.SignedOut
        published.value = Published(now, next)
        return tokens
    }

    override suspend fun write(tokens: SessionTokens) {
        publish(tokens, startsSession = true)
    }

    override suspend fun clear() = lock.withLock {
        delay(clearMillis)
        clearFailure?.let { throw it }
        publish(null)
        Unit
    }

    /** The server refused the session. */
    fun invalidate() {
        publish(null)
        check(invalidated.tryEmit(Unit))
    }

    /** The same, but the news of it has not come through [state]. */
    fun invalidateWithoutPublishing() {
        saved = null
        check(invalidated.tryEmit(Unit))
    }

    override suspend fun replace(expectedRefreshToken: String, tokens: SessionTokens) = error("not used")

    override suspend fun clearIf(expectedRefreshToken: String) = error("not used")

    /** One part of a [whole] that changes in one step, like the one `EncryptedTokenStore` keeps to itself. */
    @OptIn(ExperimentalForInheritanceCoroutinesApi::class)
    private class Part<T, R>(private val whole: StateFlow<T>, private val of: (T) -> R) : StateFlow<R> {
        override val value: R get() = of(whole.value)
        override val replayCache: List<R> get() = listOf(value)

        override suspend fun collect(collector: FlowCollector<R>): Nothing {
            whole.map(of).distinctUntilChanged().collect(collector)
            // Never reached: a state does not end.
            awaitCancellation()
        }
    }
}

/**
 * Waits until the real [app], which has just started, has made what it follows the session with, and the HTTP client
 * that comes with it. It makes them in the background, and cannot any more once the test is over and Android is gone.
 *
 * It does not wait for what the app does with them, such as reading the session or the settings, nor for what is made
 * only when somebody asks for it.
 */
internal fun awaitStartOf(app: Context) {
    EntryPointAccessors.fromApplication<DebugGraph>(app).client()
    EntryPointAccessors.fromApplication<DebugDataGraph>(app).sessionEndSteps()
}

/** The app as a whole, which a test brings to the front and sends away again. For the main thread. */
internal class FakeProcess : LifecycleOwner {
    override val lifecycle = LifecycleRegistry(this)

    fun comeToTheFront() {
        lifecycle.currentState = Lifecycle.State.STARTED
    }

    fun leave() {
        lifecycle.currentState = Lifecycle.State.CREATED
    }
}

/** What is done before a sign-out: [steps], and what [analytics] is told. */
internal fun beforeSignOut(
    scope: CoroutineScope,
    steps: Set<SessionEndStep> = emptySet(),
    analytics: Analytics = FakeAnalytics()
) = BeforeSignOut(Lazy { steps }, Lazy { analytics }, scope)

/** The app's access to [session]. Without anything else, nobody has to know of a sign-out. */
internal fun accessTo(
    session: FakeSession,
    scope: CoroutineScope,
    monitor: SessionMonitor = session,
    before: BeforeSignOut = beforeSignOut(scope),
    notices: SessionNotices = SessionNotices(session, session)
) = SessionAccess(session, monitor, session, before, notices, scope)

/** Writes down what it is told. Like the real one, it says that the user is forgotten only once it has started. */
internal class FakeAnalytics : Analytics {
    val calls = mutableListOf<String>()

    /** One of the services does not let go of the user. */
    var cannotForget = false
    private var isStarted = false
    private val waiting = mutableListOf<() -> Unit>()

    override fun start() {
        calls += "start"
        isStarted = true
        waiting.forEach { it() }
        waiting.clear()
    }

    override fun track(event: String, properties: Map<String, Any?>) {
        calls += "track $event"
    }

    override fun identify(userId: String) {
        calls += "identify $userId"
    }

    override fun reset(onForgotten: () -> Unit) {
        calls += "reset"
        if (cannotForget) return
        if (isStarted) onForgotten() else waiting += onForgotten
    }
}

internal class FakeSettings : SettingsRepository {
    /** The disk is full. */
    var failure: Exception? = null

    /** Called just before the environment changes. */
    var beforeEnvironment: suspend () -> Unit = {}
    override val settings =
        MutableStateFlow(AppSettings(AppLanguage.ENGLISH, Appearance.SYSTEM, AppEnvironment.LOCAL))

    override suspend fun setLanguage(language: AppLanguage) {
        failure?.let { throw it }
        settings.value = settings.value.copy(language = language)
    }

    override fun refreshLanguage() = Unit

    override suspend fun setAppearance(appearance: Appearance) {
        failure?.let { throw it }
        settings.value = settings.value.copy(appearance = appearance)
    }

    override suspend fun setEnvironment(environment: AppEnvironment) {
        beforeEnvironment()
        failure?.let { throw it }
        settings.value = settings.value.copy(environment = environment)
    }
}

internal class OneDispatcher(dispatcher: CoroutineDispatcher) : DispatcherProvider {
    override val main = dispatcher
    override val io = dispatcher
    override val default = dispatcher
}
