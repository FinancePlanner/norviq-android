package org.norviq.core.data.auth

import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import org.norviq.core.datastore.SessionMonitor
import org.norviq.core.datastore.SessionState

/**
 * The observers of this module, which the app sees as one.
 *
 * They keep things of one user in memory, and a sign-in puts some there before its session is saved. The app hears of
 * the end of a session from a flow, in its own time. So its word can come in the middle of the next sign-in or after
 * it, and would then take away what is the next user's. Therefore a sign-in does not wait for that word. It tells the
 * observers of the end itself, before it gives them anything, and a word that comes later is not passed on.
 *
 * So whatever a sign-in or its session gives an observer has to be given to one of these. One that the app binds beside
 * them is told of the end by the app alone, and only the order of its own calls is certain.
 */
internal class DataObservers(
    private val monitor: SessionMonitor,
    private val observers: Set<SessionLifecycleObserver>,
    /** Told the class of an error, never whose session it was. */
    private val log: (String) -> Unit
) : SessionLifecycleObserver {
    /** Held while the observers are told of an end, so that a sign-in waits until they have all heard it. */
    private val lock = Any()

    /** Between [beforeStart] and [afterStart]. */
    private var isStarting = false

    /** The app has reported an end in the meantime. */
    private var hasReport = false

    /** The last session that was started here. */
    private var started: SessionState.SignedIn? = null

    override suspend fun onSignedIn(userId: String) = tellEach { it.onSignedIn(userId) }

    override suspend fun onForeground() = tellEach { it.onForeground() }

    override suspend fun onWillInvalidate() = tellEach { it.onWillInvalidate() }

    /** The app's word that a session is over. It does not say which. */
    override fun onDidInvalidate() = synchronized(lock) {
        hasReport = isStarting
        if (!isStarting) endUnlessStartedIsIn()
    }

    /**
     * A session is about to be saved. Whoever was in before is not any more, or is about to be replaced: when this
     * returns, every observer has been told so.
     */
    fun beforeStart() = synchronized(lock) {
        isStarting = true
        end()
    }

    /** The session [sessionId] has been saved, or null if that has failed. */
    fun afterStart(sessionId: String?) = synchronized(lock) {
        isStarting = false
        if (sessionId != null) started = SessionState.SignedIn(sessionId)
        if (hasReport) {
            hasReport = false
            endUnlessStartedIsIn()
        }
    }

    /** While the session that was started last goes on, the end is that of one before it, which was told already. */
    private fun endUnlessStartedIsIn() {
        if (started == null || monitor.state.value != started) end()
    }

    @Suppress("TooGenericExceptionCaught")
    private fun end() = observers.forEach {
        try {
            it.onDidInvalidate()
        } catch (e: Exception) {
            log("Not told of the end: ${e.javaClass.name}")
        }
    }

    /** All at once: none has to wait for another, and one that fails stops nobody. */
    @Suppress("TooGenericExceptionCaught")
    private suspend fun tellEach(call: suspend (SessionLifecycleObserver) -> Unit) = coroutineScope {
        observers.forEach {
            launch {
                try {
                    call(it)
                } catch (e: Exception) {
                    // A cancellation is a failure like any other, unless it is this call that is cancelled.
                    currentCoroutineContext().ensureActive()
                    log("Not told: ${e.javaClass.name}")
                }
            }
        }
    }
}
