package org.norviq.core.data.security

import kotlinx.coroutines.flow.StateFlow

enum class AppLockResult {
    /** The app is open, and nobody had to unlock it. */
    NOT_REQUIRED,
    UNLOCKED,
    LOCKED
}

/**
 * Whether the app is locked. `AppLockManager.swift` on iOS.
 *
 * The app locks when it starts with a saved session, and when it comes back after more than 30 seconds. It then stays
 * locked, over the end of the process too, until the phone's own unlock, the right security code, the end of the
 * session or the setting opens it. What is not known counts as locked.
 *
 * A phone that has no screen lock, in an app that has no security code, is never locked: nothing could open it. If that
 * has to be looked up, the lock is up while it is.
 *
 * Nothing here signs anybody out. Only [lockAtLaunch] and the question about the code wait for the phone's storage, for
 * 5 seconds at most. The rest does not wait for it, and a failure there is logged and not thrown.
 */
interface AppLockManager {
    val isLocked: StateFlow<Boolean>

    /**
     * Decides whether the app starts locked. The first call of a process counts, and later ones only wait until it is
     * decided. A process that starts within 30 seconds after the app was left is no start but a return, and is not
     * locked, unless the phone was started in between.
     *
     * No screen of the user may be shown before this has returned: until then [isLocked] is not decided.
     */
    suspend fun lockAtLaunch(hasRestoredSession: Boolean, isEnabled: Boolean)

    /**
     * The app was left. While it is locked, that is no absence. If it is opened before it is back, the absence begins
     * then.
     */
    suspend fun appDidEnterBackground()

    /**
     * The app is back, and is locked if it was away too long. If so, [isLocked] is true before this first suspends, so
     * whoever calls it undispatched before anything is drawn covers the app in time. Asks nobody.
     *
     * Has to be called at once on every return, whether or not somebody is signed in. Until then the app counts as
     * away: it is not covered, and the time goes on. If the user is let in before that, an absence begins while they
     * use the app, and a call that comes too late locks it in front of them.
     *
     * [isAuthenticated] is null as long as nobody knows, which decides nothing.
     */
    suspend fun appDidBecomeActive(isAuthenticated: Boolean?, isEnabled: Boolean)

    /**
     * Asks for the phone's own unlock if the app is locked. Once for each return to the app: after a cancel it is up to
     * the user, with [unlock].
     */
    suspend fun enforceIfNeeded(isAuthenticated: Boolean?, isEnabled: Boolean): AppLockResult

    /**
     * Asks for the phone's own unlock for something else than the lock. If that is up already, it stays.
     *
     * The phone's screen for its PIN can cover the app for longer than 30 seconds, which is no absence once the user
     * has proved who they are. If the app is still away then, the absence begins anew. If the return has locked it
     * meanwhile, it is opened: the PIN screen of Android 10 and older answers only after the return.
     */
    suspend fun authenticateDevice(title: String): DeviceAuthResult

    /** Asks for the phone's own unlock, however often. True if this call has opened the app. */
    suspend fun unlock(): Boolean

    /**
     * Opens the app without asking: for a right security code. Also starts the count of [SecurityCodeAttemptLimiter]
     * again.
     */
    suspend fun clear()

    /**
     * For a browser or a camera that the app itself opens. If the app is left while [block] runs, a return locks it
     * only after more than 10 minutes. If it is still away when [block] ends, an absence of 30 seconds begins then.
     */
    suspend fun <T> suppressingBackgroundLock(block: suspend () -> T): T
}
