package org.norviq.core.data.security

import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds

/** An absence of exactly this long does not lock the app yet. */
internal val GRACE = 30.seconds

/**
 * The same for an absence that the app itself began, such as signing in with a provider in the browser. It is as long
 * as such a sign-in is good for: see `PendingOAuthFlowStore`.
 */
internal val GRACE_OF_A_TRIP = 600.seconds

/**
 * How long nobody has looked at the open app. While it is locked, there is no absence: it has nothing left to lock.
 *
 * It is measured with [sinceBoot]: nobody can set that clock back, and it goes on while the phone sleeps. [storage] is
 * told what a new process has to know to judge the same.
 *
 * Only for [LockState], which makes one call at a time.
 */
internal class Absence(private val storage: LockStorage, private val sinceBoot: () -> Duration) {
    /** Until the start is over, the saved time is that of the last process, and stays. */
    var isSaved = false

    /** Whether the app is out of sight, locked or not. */
    private var isAway = false

    /** How many trips are under way that the app itself began. */
    private var trips = 0

    /** A return after this moment locks. Null if there is no absence. */
    private var locksAfter: Duration? = null

    val isTrip: Boolean get() = trips > 0
    val isTooLong: Boolean get() = locksAfter?.let { sinceBoot() > it } ?: false

    fun leave(isLocked: Boolean) {
        isAway = true
        if (!isLocked) begin()
        save()
    }

    /** What the absence means is up to the caller, and as long as nobody knows, it stays. */
    fun comeBack() {
        isAway = false
    }

    /** The app is locked, or was in sight. */
    fun forget() {
        locksAfter = null
        save()
    }

    /**
     * The app is open. If that comes while it is away, nobody has seen it: [wasLocked] until now, its absence begins
     * now. Otherwise it goes on.
     */
    fun open(wasLocked: Boolean) {
        if (!isAway) {
            locksAfter = null
        } else if (wasLocked) {
            begin()
        }
        save()
    }

    /** Whoever has the phone has proved who they are, for something else than the lock. In sight, nothing changes. */
    fun beginAnew() {
        if (!isAway) return
        begin()
        save()
    }

    fun beginTrip() {
        trips++
    }

    /** If the app is still away after the last one, it is like any other absence from now on. */
    fun endTrip(isLocked: Boolean) {
        trips--
        if (isTrip || !isAway || isLocked) return
        val limit = sinceBoot() + GRACE
        locksAfter = minOf(locksAfter ?: limit, limit)
        save()
    }

    private fun begin() {
        locksAfter = sinceBoot() + if (isTrip) GRACE_OF_A_TRIP else GRACE
    }

    /** A new process knows of no trip, so nothing is saved during one. What it does not find locks the app. */
    fun save() {
        if (!isSaved) return
        val end = locksAfter.takeIf { isAway && !isTrip }
        if (end == null) storage.forgetTimeOfLeaving() else storage.saveTimeOfLeaving(GRACE - (end - sinceBoot()))
    }
}
