package org.norviq.core.data.security

import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.async
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.withTimeoutOrNull
import org.norviq.core.data.auth.SessionLifecycleObserver
import org.norviq.core.data.security.AppLockResult.LOCKED
import org.norviq.core.data.security.AppLockResult.NOT_REQUIRED
import org.norviq.core.data.security.AppLockResult.UNLOCKED

/** Nobody waits longer than this to learn that the app may be open. A Keystore can hang until the next restart. */
internal val MAX_WAIT = 5.seconds

/**
 * [LockState] decides, and this asks what has to be waited for: the user, and the storage. Only [LockState.open],
 * [LockState.clear] and a proof given to [LockState.whileAsking] open the app.
 */
internal class AppLockManagerImpl(
    private val state: LockState,
    private val storage: LockStorage,
    private val methods: UnlockMethods,
    private val scope: CoroutineScope,
    /** In the language of the app, which can change: asked each time. */
    private val promptTitle: () -> String,
    /** Told the class of an error, never its message. */
    private val log: (String) -> Unit
) : AppLockManager,
    SessionLifecycleObserver {
    override val isLocked: StateFlow<Boolean> = state.isLocked

    override suspend fun lockAtLaunch(hasRestoredSession: Boolean, isEnabled: Boolean) {
        if (!state.beginLaunch()) {
            // The first one has the same limit, but its thread can be busy. Then nobody knows, and that locks.
            withTimeoutOrNull(MAX_WAIT) { state.launchDecided.join() } ?: state.endLaunch(isOpen = false)
            return
        }
        var isOpen = false
        try {
            // In every process, whether or not the answer below needs it.
            storage.askForBootCount()
            isOpen = !hasRestoredSession ||
                !isEnabled ||
                scope.isCertain(log) { storage.wasLeftJustNow() || methods.areNone() }
        } finally {
            // Also if the caller is cancelled. There is no second start that could make up for it.
            state.endLaunch(isOpen)
        }
    }

    override suspend fun appDidEnterBackground() = state.leave()

    override suspend fun appDidBecomeActive(isAuthenticated: Boolean?, isEnabled: Boolean) {
        when {
            isAuthenticated == true && isEnabled ->
                state.comeBack(isDecided = true)?.let { openIfNothingCould(it) }

            else -> {
                state.comeBack(isDecided = false)
                if (isAuthenticated != null) state.clear()
            }
        }
    }

    override suspend fun enforceIfNeeded(isAuthenticated: Boolean?, isEnabled: Boolean): AppLockResult {
        if (isAuthenticated != true || !isEnabled) return NOT_REQUIRED
        val lock = state.lockToOpen(isAutomatic = true)
        val isUnlocked = when {
            lock == null -> false

            methods.canAsk() -> openWithDevice(lock)

            else -> {
                openIfNothingCould(lock)
                false
            }
        }
        // The session can have ended while the user was asked, and then the app is open as well.
        return if (isUnlocked) {
            UNLOCKED
        } else if (isLocked.value) {
            LOCKED
        } else {
            NOT_REQUIRED
        }
    }

    override suspend fun authenticateDevice(title: String): DeviceAuthResult = if (methods.canAsk()) {
        state.whileAsking(ifBusy = DeviceAuthResult.FAILED, isProof = { it == DeviceAuthResult.AUTHENTICATED }) {
            methods.ask(title)
        }
    } else {
        DeviceAuthResult.UNAVAILABLE
    }

    override suspend fun unlock(): Boolean {
        val lock = state.lockToOpen(isAutomatic = false) ?: return false
        return if (methods.canAsk()) openWithDevice(lock) else openIfNothingCould(lock)
    }

    override suspend fun clear() = state.clear()

    override fun onDidInvalidate() = state.clear()

    override suspend fun <T> suppressingBackgroundLock(block: suspend () -> T): T = state.onTrip(block)

    private suspend fun openWithDevice(lock: LockState.Lock): Boolean = state.whileAsking(ifBusy = false) {
        methods.ask(promptTitle()) == DeviceAuthResult.AUTHENTICATED && state.open(lock)
    }

    /**
     * For a phone without a screen lock, in an app without a code. Looked up again at every attempt: the storage may
     * not have answered the last time, or the user has removed the screen lock, which takes the PIN that it had.
     */
    private suspend fun openIfNothingCould(lock: LockState.Lock): Boolean =
        !methods.canAsk() && scope.isCertain(log) { methods.areNone() } && state.open(lock)
}

/**
 * Whether [question] is answered with yes within [MAX_WAIT]. A failure and no answer are a no. It is asked in this
 * scope and not by the caller, who could not leave a Keystore that hangs: a call to it does not end when it is
 * cancelled.
 */
@Suppress("TooGenericExceptionCaught")
private suspend fun CoroutineScope.isCertain(log: (String) -> Unit, question: suspend () -> Boolean): Boolean {
    val asked = async {
        try {
            question()
        } catch (e: Exception) {
            currentCoroutineContext().ensureActive()
            log("Lock not looked up: ${e.javaClass.name}")
            false
        }
    }
    return try {
        withTimeoutOrNull(MAX_WAIT) { asked.await() } ?: false.also { log("Lock not looked up: no answer") }
    } finally {
        asked.cancel()
    }
}
