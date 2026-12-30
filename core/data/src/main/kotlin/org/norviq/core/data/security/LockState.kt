package org.norviq.core.data.security

import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** An absence of exactly this long does not lock the app yet. */
internal val GRACE = 30.seconds

/**
 * What is decided about the lock, each thing in one step. No step waits for the storage or for the user, so it can be
 * made from anywhere, the main thread and the end of a session included.
 *
 * An absence is measured with [sinceBoot]: nobody can set that clock back, and it goes on while the phone sleeps.
 */
internal class LockState(private val storage: LockStorage, private val sinceBoot: () -> Duration) {
    /**
     * The lock, from going up to being opened. The next time it is another one. So whoever has waited for something
     * opens the lock that was up when they asked, and never that of a later session.
     */
    class Lock {
        /** The user was asked since the last return to the app. */
        var hasAsked = false
    }

    private enum class Launch { AHEAD, UNDER_WAY, OVER }

    private val monitor = Any()
    private var launch = Launch.AHEAD
    private var lock: Lock? = null
    private var leftAt: Duration? = null

    /** The question that the user is asked at the moment. */
    private var question: Any? = null

    /** How many calls of [withoutAbsence] are running. */
    private var excuses = 0

    private val isUp = MutableStateFlow(false)
    val isLocked: StateFlow<Boolean> = isUp.asStateFlow()

    /** True for the first call. Until [endLaunch] the saved time of leaving stays: it is that of the last process. */
    fun beginLaunch(): Boolean = synchronized(monitor) {
        (launch == Launch.AHEAD).also { if (it) launch = Launch.UNDER_WAY }
    }

    /** If the session has ended in the meantime, this comes too late. A lock that is up by now stays. */
    fun endLaunch(isOpen: Boolean) = synchronized(monitor) {
        if (launch != Launch.UNDER_WAY) return@synchronized
        launch = Launch.OVER
        when {
            isOpen -> storage.forgetTimeOfLeaving()
            lock == null -> lockUp()
        }
    }

    fun leave() = synchronized(monitor) {
        if (excuses > 0) return@synchronized
        val up = lock
        if (up == null) {
            leftAt = sinceBoot()
            if (launch == Launch.OVER) storage.saveTimeOfLeaving()
        } else if (question == null) {
            // The question itself can send the app to the background, and must not earn another one.
            up.hasAsked = false
        }
    }

    /** The lock, if it goes up now. */
    fun comeBack(): Lock? = synchronized(monitor) {
        val left = leftAt
        when {
            lock != null -> null

            left != null && sinceBoot() - left > GRACE -> lockUp()

            else -> {
                leftAt = null
                if (launch == Launch.OVER) storage.forgetTimeOfLeaving()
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

    /** What [ask] gives, which asks the user. If there is a question already, [ask] is left out for [ifBusy]. */
    suspend fun <T> whileAsking(ifBusy: T, ask: suspend () -> T): T {
        val mine = Any()
        val isFirst = synchronized(monitor) { (question == null).also { if (it) question = mine } }
        if (!isFirst) return ifBusy
        try {
            return ask()
        } finally {
            synchronized(monitor) { if (question === mine) question = null }
        }
    }

    /** While [block] runs, leaving the app is no absence. */
    suspend fun <T> withoutAbsence(block: suspend () -> T): T {
        synchronized(monitor) { excuses++ }
        try {
            return block()
        } finally {
            synchronized(monitor) { excuses-- }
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
        if (launch == Launch.UNDER_WAY) launch = Launch.OVER
        question = null
        open()
    }

    private fun lockUp(): Lock = Lock().also {
        lock = it
        isUp.value = true
    }

    /** The storage is told in here too. So its changes are in the order of these steps, whoever makes them. */
    private fun open() {
        lock = null
        leftAt = null
        storage.forgetTimeOfLeaving()
        storage.resetAttempts()
        isUp.value = false
    }
}
