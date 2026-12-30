package org.norviq.core.data.security

import kotlin.time.Duration
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.norviq.core.datastore.AppLockPreferences
import org.norviq.core.datastore.TimeOfLeaving

/**
 * What the lock leaves for the next process.
 *
 * Nobody waits for a change. But each has asked for its turn when the call returns, which is why it starts
 * undispatched. So the changes are made in the order of the calls, however slow the storage is, and none of a session
 * comes after those of the next. [askForBootCount] is no change: it takes no turn and does not start on the caller's
 * thread.
 */
internal class LockStorage(
    private val preferences: AppLockPreferences,
    private val attempts: SecurityCodeAttemptLimiter,
    private val clock: BootClock,
    /** Has no handler for an exception, so none may get there: it would end the app. */
    private val scope: CoroutineScope,
    /** Told the class of an error, never a time or a count. */
    private val log: (String) -> Unit
) {
    /** Whoever asks first is served first. */
    private val turn = Mutex()

    /** The app was left [sinceBoot], as [BootClock] has it. */
    fun saveTimeOfLeaving(sinceBoot: Duration) = change("Time of leaving not saved") {
        turn.withLock {
            val bootCount = clock.bootCount()
            // Not known, a time says nothing, and neither does that of an earlier leaving.
            if (bootCount == null) {
                preferences.clear()
            } else {
                preferences.setBackgroundedAt(TimeOfLeaving(bootCount, sinceBoot))
            }
        }
    }

    fun forgetTimeOfLeaving() = change("Time of leaving not forgotten") { turn.withLock { preferences.clear() } }

    fun resetAttempts() = change("Wrong codes not reset") { attempts.reset() }

    /**
     * Asks [clock] how often the phone was started, so that the answer is there when the app is left: that is told on
     * the main thread, with the monitor of [LockState] held. Not on the thread of the caller, and nobody waits for it.
     * An app that is left before the answer is there asks again.
     */
    fun askForBootCount() = change("Boot count not asked for", CoroutineStart.DEFAULT) { clock.bootCount() }

    /**
     * Whether the app was left so short a time ago that its end was not noticed.
     *
     * Only for as long as the phone runs: its time begins anew with every start, so what was saved before the last one
     * says nothing, and neither does anything if Android does not tell one start from the next.
     */
    suspend fun wasLeftJustNow(): Boolean {
        val left = turn.withLock { preferences.backgroundedAt() } ?: return false
        return left.bootCount == clock.bootCount() && clock.sinceBoot() - left.sinceBoot in Duration.ZERO..GRACE
    }

    @Suppress("TooGenericExceptionCaught")
    private fun change(
        failure: String,
        start: CoroutineStart = CoroutineStart.UNDISPATCHED,
        block: suspend () -> Unit
    ) {
        scope.launch(start = start) {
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
