package org.norviq.app.start

import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.eventFlow
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.merge
import kotlinx.coroutines.job
import kotlinx.coroutines.launch
import kotlinx.coroutines.plus
import org.norviq.app.di.AppScope
import org.norviq.app.di.ProcessLifecycle
import org.norviq.core.data.auth.SessionEndStep
import org.norviq.core.data.auth.SessionLifecycleObserver
import org.norviq.core.datastore.SessionMonitor
import org.norviq.core.datastore.SessionState
import org.norviq.core.network.SessionTokens
import org.norviq.core.network.TokenStore
import org.norviq.core.network.userId

/**
 * Tells every [SessionLifecycleObserver] when a session begins and ends, whoever ended it and whether or not a screen
 * is open, and when the app comes to the front in one.
 *
 * It hears of that from a flow, so a little later than it happens. Each observer is told of an end before it is told of
 * the next session. What a sign-in needs before that is up to `SessionStarter`.
 */
@Singleton
internal class SessionObservers @Inject constructor(
    private val observers: Set<@JvmSuppressWildcards SessionLifecycleObserver>,
    private val monitor: SessionMonitor,
    private val store: TokenStore,
    /** The whole app, whichever of its screens is open. */
    @param:ProcessLifecycle private val process: LifecycleOwner,
    @param:AppScope private val scope: CoroutineScope
) : SessionEndStep {
    /** The session that the observers know of. What they do about it ends with [calls]. */
    private class Known(val sessionId: String, val calls: CoroutineScope)

    /** Only [follow] touches it, one thing after the other. */
    private var known: Known? = null

    /** Until the process ends. */
    suspend fun follow() {
        val returns = process.lifecycle.eventFlow.filter { it == Lifecycle.Event.ON_START }
        // In one flow, so that nobody comes to the front of a session that the observers have not heard of.
        merge(monitor.state, returns.map { null }).collect { state ->
            if (state == null) known?.tell { it.onForeground() } else sessionIs(state)
        }
    }

    private suspend fun sessionIs(state: SessionState) {
        val sessionId = (state as? SessionState.SignedIn)?.sessionId
        if (sessionId == known?.sessionId) return
        // One session can follow another so fast that nobody saw the end of the first.
        known?.let { tellOfTheEnd(it) }
        known = sessionId?.let { Known(it, scope + SupervisorJob(scope.coroutineContext.job)) }
        known?.let { tellOfTheStart(it) }
    }

    /** What an observer still does about the session is called off first, or it would come after the end. */
    private suspend fun tellOfTheEnd(session: Known) {
        session.calls.cancel()
        observers.forEach { attempt("told of the end") { it.onDidInvalidate() } }
    }

    private suspend fun tellOfTheStart(session: Known) {
        var userId: String? = null
        attempt("told of the start") {
            val tokens = store.read()?.takeIf { it.sessionId == session.sessionId }
            // As iOS writes it, and as the flags of the onboarding are kept.
            userId = tokens?.let { it.userId?.toString()?.uppercase().orEmpty() }
        }
        // Null if it is over by now, which the flow is about to say.
        val id = userId ?: return
        session.tell { it.onSignedIn(id) }
    }

    /** Each on its own: nobody waits for them, and one that fails stops nobody. */
    private fun Known.tell(call: suspend (SessionLifecycleObserver) -> Unit) = observers.forEach {
        calls.launch { attempt("told of the session") { call(it) } }
    }

    /** For a sign-out that the user chose. It is over when all have answered, and the limit is the caller's. */
    override suspend fun beforeEnd(tokens: SessionTokens) = coroutineScope {
        observers.forEach { launch { attempt("told that the end is near") { it.onWillInvalidate() } } }
    }
}
