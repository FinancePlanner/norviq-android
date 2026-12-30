package org.norviq.core.data.security

import kotlin.time.Duration
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * What is decided about the lock, each thing in one step. No step waits for the storage or for the user, so it can be
 * made from anywhere, the main thread and the end of a session included.
 *
 * Two things about its monitor. Whoever collects [isLocked] on `Main.immediate`, or undispatched, can run inside it, so
 * a collector must not block. And the end of a session comes with the lock of `DataObservers` held: that one is taken
 * first and this one second, so nothing in here may call back to `DataObservers`.
 */
internal class LockState(private val storage: LockStorage, sinceBoot: () -> Duration) {
    /**
     * The lock, from going up to being opened. The next time it is another one. So whoever has waited for something
     * opens the lock that was up when they asked, and never that of a later session.
     */
    class Lock {
        /** The user was asked since the last return to the app. */
        var hasAsked = false
    }

    private val monitor = Any()
    private var hasLaunched = false
    private val launch = CompletableDeferred<Unit>()

    /** Completes when it is decided how the app starts. */
    val launchDecided: Job get() = launch
    private var lock: Lock? = null
    private val absence = Absence(storage, sinceBoot)

    /** The question that the user is asked at the moment. */
    private var question: Any? = null

    private val isUp = MutableStateFlow(false)
    val isLocked: StateFlow<Boolean> = isUp.asStateFlow()

    /** True for the first call. */
    fun beginLaunch(): Boolean = synchronized(monitor) { !hasLaunched.also { hasLaunched = true } }

    /** Only the first one counts, also if that is the end of the session. A lock that is up by now stays. */
    fun endLaunch(isOpen: Boolean) = synchronized(monitor) {
        if (launch.isCompleted) return@synchronized
        absence.isSaved = true
        if (isOpen || lock != null) absence.save() else lockUp()
        // Last: whoever waits for it looks at the lock next.
        launch.complete(Unit)
    }

    fun leave() = synchronized(monitor) {
        // The question itself can send the app to the background, and must not earn another one. Nor does a trip.
        if (question == null && !absence.isTrip) lock?.hasAsked = false
        absence.leave(isLocked = lock != null)
    }

    /**
     * The app is in sight again. Returns the lock, if it goes up now. If the return [isDecided] by nobody yet, an
     * absence is kept for later.
     */
    fun comeBack(isDecided: Boolean): Lock? = synchronized(monitor) {
        absence.comeBack()
        when {
            !isDecided || lock != null -> null

            absence.isTooLong -> lockUp()

            else -> {
                absence.forget()
                null
            }
        }
    }

    /**
     * The lock, if it is up and the user may be asked to open it. [isAutomatic] if the user has not asked for that,
     * which is good for one time in every return to the app.
     */
    fun lockToOpen(isAutomatic: Boolean): Lock? = synchronized(monitor) {
        lock?.takeIf { question == null && !(isAutomatic && it.hasAsked) }?.also { it.hasAsked = true }
    }

    /**
     * What [ask] gives, which asks the user. If there is a question already, [ask] is left out for [ifBusy].
     *
     * If the answer [isProof] of who the user is, for something else than the lock, the time that it took is no
     * absence: the phone can have a screen of its own for the PIN. So the absence begins anew, and a lock that has gone
     * up during the question is opened. One that was up before stays, and so does that of a session that began later.
     */
    suspend fun <T> whileAsking(ifBusy: T, isProof: (T) -> Boolean = { false }, ask: suspend () -> T): T {
        val mine = Any()
        var before: Lock? = null
        val isFirst = synchronized(monitor) {
            before = lock
            (question == null).also { if (it) question = mine }
        }
        if (!isFirst) return ifBusy
        try {
            val answer = ask()
            synchronized(monitor) {
                if (question === mine && isProof(answer)) {
                    if (lock == null) {
                        absence.beginAnew()
                    } else if (lock !== before) {
                        open()
                    }
                }
            }
            return answer
        } finally {
            synchronized(monitor) { if (question === mine) question = null }
        }
    }

    /** While [block] runs, leaving the app is a trip, which has a longer limit. */
    suspend fun <T> onTrip(block: suspend () -> T): T {
        synchronized(monitor) { absence.beginTrip() }
        try {
            return block()
        } finally {
            synchronized(monitor) { absence.endTrip(isLocked = lock != null) }
        }
    }

    /** False if [asked] is not the lock that is up. */
    fun open(asked: Lock): Boolean = synchronized(monitor) {
        (lock === asked).also { if (it) open() }
    }

    /**
     * Opens the app, whatever is up or under way. A question that is still there is not one of what comes next, and
     * must not stand in its way.
     */
    fun clear() = synchronized(monitor) {
        absence.isSaved = true
        question = null
        open()
        if (hasLaunched) launch.complete(Unit)
    }

    private fun lockUp(): Lock = Lock().also {
        lock = it
        absence.forget()
        isUp.value = true
    }

    /** The storage is told in here too. So its changes are in the order of these steps, whoever makes them. */
    private fun open() {
        absence.open(wasLocked = lock != null)
        lock = null
        storage.resetAttempts()
        isUp.value = false
    }
}
