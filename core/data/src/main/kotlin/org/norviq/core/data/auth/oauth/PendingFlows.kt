package org.norviq.core.data.auth.oauth

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.norviq.core.data.auth.SessionLifecycleObserver
import org.norviq.core.data.auth.oauth.OAuthException.Kind
import org.norviq.core.datastore.PendingOAuthFlow
import org.norviq.core.datastore.PendingOAuthFlow.Purpose
import org.norviq.core.datastore.PendingOAuthFlowStore

/**
 * Whose the saved flow is. It is exchanged by whoever takes it, which only one can.
 *
 * While an [Attempt] is under way in this process, the flow is its own. A saved flow without one is of a process that
 * is gone, and goes to the first who asks.
 */
internal class PendingFlows(
    store: PendingOAuthFlowStore,
    /**
     * For the storage and the end of a session. Has no handler for an exception, so none may get there: it would end
     * the app.
     */
    private val scope: CoroutineScope,
    /** Told the class of an error, never anything of a flow. */
    log: (String) -> Unit
) : SessionLifecycleObserver {
    private val storage = FlowStorage(store, scope, log)

    /** A call of this process, from its start until it is over. */
    class Attempt(val purpose: Purpose)

    /** Whoever asks first is served first, which [onDidInvalidate] counts on. */
    private val turn = Mutex()
    private var current: Attempt? = null

    /** Nothing in the file counts, even if it could not be removed from there. */
    private var isVoid = false

    private val hasLeftOver get() = current == null && !isVoid

    /** Takes the place of the attempt before, and of what an earlier process has saved. */
    suspend fun begin(purpose: Purpose): Attempt = turn.withLock {
        forget()
        Attempt(purpose).also { current = it }
    }

    /** Best effort: a flow that could not be saved can only not be finished by another process. */
    suspend fun save(attempt: Attempt, flow: PendingOAuthFlow) = turn.withLock {
        requireCurrent(attempt)
        if (storage.save(flow)) isVoid = false
    }

    /**
     * Before the exchange. The next process must not repeat it, so the flow is no longer saved then.
     *
     * @throws OAuthException `CANCELLED` if the flow is not that of [attempt] any more.
     */
    suspend fun take(attempt: Attempt) = turn.withLock {
        requireCurrent(attempt)
        forget()
    }

    /** Has to be called however the attempt has ended, and works for a caller that is cancelled too. */
    suspend fun end(attempt: Attempt) = withContext(NonCancellable) {
        turn.withLock {
            if (current === attempt) {
                forget()
                current = null
            }
        }
    }

    /** What an earlier process has left. */
    suspend fun saved(): PendingOAuthFlow? = turn.withLock { if (hasLeftOver) storage.load() else null }

    /**
     * What that is for.
     *
     * @throws java.io.IOException if the storage fails or does not answer: there may be one or none.
     */
    suspend fun savedPurpose(): Purpose? = turn.withLock { if (hasLeftOver) storage.loadOrThrow()?.purpose else null }

    /** False if [flow] is no longer there: somebody else has taken it, or it has ended. */
    suspend fun takeSaved(flow: PendingOAuthFlow): Boolean = turn.withLock {
        (hasLeftOver && storage.load() == flow).also { if (it) forget() }
    }

    /**
     * For a caller who was cancelled, at whatever point: nobody finishes what an earlier process has left. The flow of
     * an [Attempt] is not touched.
     */
    suspend fun forgetSaved() = withContext(NonCancellable) {
        turn.withLock { if (current == null) forget() }
    }

    /**
     * A flow goes with the session it was begun in, and so does one that an earlier process has left.
     *
     * A sign-in under way is not of that session: it begins when nobody is in any more, and the word of the end can
     * come after that. Its flow ends with its caller.
     *
     * Has asked for its [turn] when it returns, which is why it starts undispatched. So whatever begins after the word
     * comes after it, however slow the storage is.
     */
    override fun onDidInvalidate() {
        scope.launch(start = CoroutineStart.UNDISPATCHED) {
            turn.withLock {
                if (current?.purpose != Purpose.LOGIN) {
                    current = null
                    forget()
                }
            }
        }
    }

    private fun requireCurrent(attempt: Attempt) {
        if (current !== attempt) throw OAuthException(Kind.CANCELLED)
    }

    /** Not to be stopped halfway: the caller can be gone, and the flow would be there for the next user. */
    private suspend fun forget() = withContext(NonCancellable) {
        isVoid = true
        storage.clear()
    }
}
