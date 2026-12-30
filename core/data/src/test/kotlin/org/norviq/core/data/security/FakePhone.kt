package org.norviq.core.data.security

import java.time.Instant
import kotlin.time.Duration
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.seconds
import kotlin.time.toJavaDuration
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.TestScope
import org.norviq.core.common.NowProvider
import org.norviq.core.datastore.AppLockPreferences

/** In memory. */
internal class FakeAppLockPreferences : AppLockPreferences {
    /** Runs first in every call, and is told which. Can take long, or fail. */
    var during: suspend (String) -> Unit = {}

    /** What was changed, in this order. */
    val changes = mutableListOf<String>()
    var leftAt: Instant? = null
    var wrongCodes = 0
    override val biometricLockEnabled = MutableStateFlow(true)

    override suspend fun setBiometricLockEnabled(enabled: Boolean) = error("Not up to the lock")

    override suspend fun backgroundedAt(): Instant? {
        during("read")
        return leftAt
    }

    override suspend fun setBackgroundedAt(time: Instant) = change("left") { leftAt = time }

    override suspend fun failedCodeAttempts(): Int = wrongCodes

    override suspend fun addFailedCodeAttempt(): Int {
        change("wrong") { wrongCodes++ }
        return wrongCodes
    }

    override suspend fun resetFailedCodeAttempts() = change("reset") { wrongCodes = 0 }

    override suspend fun clear() = change("forget") { leftAt = null }

    private suspend fun change(name: String, change: () -> Unit) {
        during(name)
        changes += name
        change()
    }
}

/** Whether there is a code, which is all that the lock asks. */
internal class FakeSecurityCode : SecurityCodeManager {
    var hasCode = false

    /** Runs before the answer. Can take long, or fail. */
    var during: suspend () -> Unit = {}

    override suspend fun isEnabled(): Boolean {
        during()
        return hasCode
    }

    override suspend fun setCode(code: String) = error("not used")

    override suspend fun verify(code: String) = error("not used")

    override suspend fun changeCode(current: String, new: String) = error("not used")

    override suspend fun removeCode(current: String) = error("not used")

    override suspend fun forget() = error("not used")
}

/** The phone's own unlock. */
internal class FakeDevice : DeviceAuthenticator {
    var available = DeviceAuthenticator.Availability.AVAILABLE
    var availabilityFailure: Exception? = null

    /** The titles of the questions so far. */
    val asked = mutableListOf<String>()

    /** What the user does. */
    var answer: suspend () -> DeviceAuthResult = { DeviceAuthResult.FAILED }

    override fun availability(): DeviceAuthenticator.Availability {
        availabilityFailure?.let { throw it }
        return available
    }

    override suspend fun authenticate(title: String): DeviceAuthResult {
        asked += title
        return answer()
    }
}

/** A phone with the app on it. Its storage and its user do what the test says. */
internal class FakePhone {
    /** The storage works in the background of this one, on the same clock. */
    val test = TestScope()
    val preferences = FakeAppLockPreferences()
    val code = FakeSecurityCode()
    val device = FakeDevice()
    val log = mutableListOf<String>()

    /** What the clock of the phone shows. The user can set it. */
    var time: Instant = Instant.ofEpochSecond(1_800_000_000)
    private var sinceBoot = 1.hours

    fun wait(duration: Duration) {
        time += duration.toJavaDuration()
        sinceBoot += duration
    }

    fun limiter(): SecurityCodeAttemptLimiter = SecurityCodeAttemptLimiterImpl(preferences)

    /** The app in a new process, which has not decided yet whether it starts locked. */
    fun start(attempts: SecurityCodeAttemptLimiter = limiter()): AppLockManagerImpl {
        val scope = test.backgroundScope
        val storage = LockStorage(preferences, attempts, NowProvider { time }, scope, log::add)
        return AppLockManagerImpl(
            LockState(storage) { sinceBoot },
            storage,
            UnlockMethods(device, code, log::add),
            scope,
            log::add
        )
    }

    /** The app in a new process, open: somebody signs in there. */
    suspend fun startOpen(attempts: SecurityCodeAttemptLimiter = limiter()) = start(attempts).apply {
        lockAtLaunch(hasRestoredSession = false, isEnabled = true)
    }

    /** The app, locked after 45 seconds away. The user has cancelled the question. */
    suspend fun startLocked(attempts: SecurityCodeAttemptLimiter = limiter()) = startOpen(attempts).apply {
        beAwayFor(45.seconds)
        comeBack()
        check(isLocked.value)
    }

    suspend fun AppLockManager.beAwayFor(duration: Duration) {
        appDidEnterBackground()
        wait(duration)
    }
}

/** As the app calls it when it comes to the front. */
internal suspend fun AppLockManager.comeBack(): AppLockResult {
    appDidBecomeActive(isAuthenticated = true, isEnabled = true)
    return enforceIfNeeded(isAuthenticated = true, isEnabled = true)
}
