package org.norviq.core.data.security

import kotlin.time.Duration
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.TestScope
import org.norviq.core.datastore.AppLockPreferences
import org.norviq.core.datastore.TimeOfLeaving

/** In memory. */
internal class FakeAppLockPreferences : AppLockPreferences {
    /** Runs first in every call, and is told which. Can take long, or fail. */
    var during: suspend (String) -> Unit = {}

    /** What was changed, in this order. */
    val changes = mutableListOf<String>()
    var leftAt: TimeOfLeaving? = null
    var wrongCodes = 0
    override val biometricLockEnabled = MutableStateFlow(true)

    override suspend fun setBiometricLockEnabled(enabled: Boolean) = error("Not up to the lock")

    override suspend fun backgroundedAt(): TimeOfLeaving? {
        during("read")
        return leftAt
    }

    override suspend fun setBackgroundedAt(time: TimeOfLeaving) = change("left") { leftAt = time }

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

    /** How often it was started. Null if it does not say. */
    var bootCount: Int? = 7
    var sinceBoot = 1.hours

    /** How often it was asked how often it was started. */
    var bootCountQuestions = 0

    /** Runs before that answer. Can fail. */
    var beforeBootCount: () -> Unit = {}

    private val clock = object : BootClock {
        override fun sinceBoot() = this@FakePhone.sinceBoot

        override fun bootCount(): Int? {
            bootCountQuestions++
            beforeBootCount()
            return this@FakePhone.bootCount
        }
    }

    fun wait(duration: Duration) {
        sinceBoot += duration
    }

    /** The phone is off and on again. */
    fun restart() {
        bootCount = bootCount?.plus(1)
        sinceBoot = Duration.ZERO
    }

    /** What is saved of an app that was left so long [ago]. */
    fun leftBefore(ago: Duration) = TimeOfLeaving(checkNotNull(bootCount), sinceBoot - ago)

    /** What the app gives as the title of the question that opens the lock. */
    var promptTitle = "Unlock Norviq"

    fun limiter(): SecurityCodeAttemptLimiter = SecurityCodeAttemptLimiterImpl(preferences)

    fun storage(attempts: SecurityCodeAttemptLimiter, scope: CoroutineScope) =
        LockStorage(preferences, attempts, clock, scope, log::add)

    /** The app in a new process, which has not decided yet whether it starts locked. */
    fun start(attempts: SecurityCodeAttemptLimiter = limiter()): AppLockManagerImpl {
        val scope = test.backgroundScope
        val storage = storage(attempts, scope)
        return AppLockManagerImpl(
            LockState(storage, clock::sinceBoot),
            storage,
            UnlockMethods(device, code, log::add),
            scope,
            { promptTitle },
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
