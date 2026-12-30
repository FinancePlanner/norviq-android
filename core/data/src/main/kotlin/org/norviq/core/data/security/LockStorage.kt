package org.norviq.core.data.security

import java.time.Duration as JavaDuration
import kotlin.time.Duration
import kotlin.time.toJavaDuration
import kotlin.time.toKotlinDuration
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.norviq.core.common.NowProvider
import org.norviq.core.datastore.AppLockPreferences

/**
 * What the lock leaves for the next process.
 *
 * Nobody waits for a change. But each has asked for its turn when the call returns, which is why it starts
 * undispatched. So the changes are made in the order of the calls, however slow the storage is, and none of a session
 * comes after those of the next.
 */
internal class LockStorage(
    private val preferences: AppLockPreferences,
    private val attempts: SecurityCodeAttemptLimiter,
    private val now: NowProvider,
    /** Has no handler for an exception, so none may get there: it would end the app. */
    private val scope: CoroutineScope,
    /** Told the class of an error, never a time or a count. */
    private val log: (String) -> Unit
) {
    /** Whoever asks first is served first. */
    private val turn = Mutex()

    fun saveTimeOfLeaving(ago: Duration) {
        val time = now.now() - ago.toJavaDuration()
        change("Time of leaving not saved") { turn.withLock { preferences.setBackgroundedAt(time) } }
    }

    fun forgetTimeOfLeaving() = change("Time of leaving not forgotten") { turn.withLock { preferences.clear() } }

    fun resetAttempts() = change("Wrong codes not reset") { attempts.reset() }

    /**
     * Whether the app was left so short a time ago that its end was not noticed. The clock can have been set back, so a
     * time that is still to come says nothing.
     */
    suspend fun wasLeftJustNow(): Boolean {
        val left = turn.withLock { preferences.backgroundedAt() } ?: return false
        return JavaDuration.between(left, now.now()).toKotlinDuration() in Duration.ZERO..GRACE
    }

    @Suppress("TooGenericExceptionCaught")
    private fun change(failure: String, block: suspend () -> Unit) {
        scope.launch(start = CoroutineStart.UNDISPATCHED) {
            try {
                block()
            } catch (e: Exception) {
                // A cancellation is a failure like any other, unless it is this change that is cancelled.
                currentCoroutineContext().ensureActive()
                log("$failure: ${e.javaClass.name}")
            }
        }
    }
}
