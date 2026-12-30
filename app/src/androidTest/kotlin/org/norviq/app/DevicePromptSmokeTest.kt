package org.norviq.app

import android.content.Intent
import android.os.Build
import android.os.ParcelFileDescriptor
import android.os.SystemClock
import android.util.Log
import android.view.Surface
import android.view.accessibility.AccessibilityNodeInfo
import androidx.lifecycle.Lifecycle
import androidx.test.core.app.ActivityScenario
import androidx.test.platform.app.InstrumentationRegistry
import dagger.hilt.android.EntryPointAccessors
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.async
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assume.assumeNotNull
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Test
import org.norviq.app.di.DebugDataGraph
import org.norviq.core.data.security.DeviceAuthResult
import org.norviq.core.data.security.DeviceAuthResult.AUTHENTICATED
import org.norviq.core.data.security.DeviceAuthResult.FAILED
import org.norviq.core.data.security.DeviceAuthenticator.Availability

/**
 * The phone's own prompt, which only a phone has. Left out unless it is told the PIN, so CI leaves it out. By hand, on
 * an emulator in English that knows no finger and no face:
 *
 * ```
 * adb -s emulator-5580 shell locksettings set-pin 1111
 * adb -s emulator-5580 shell am instrument -w -e class org.norviq.app.DevicePromptSmokeTest -e pin 1111 \
 *     org.norviq.app.debug.test/androidx.test.runner.AndroidJUnitRunner
 * ```
 *
 * `adb logcat -s DevicePrompt` says which window covers the app each time.
 */
class DevicePromptSmokeTest {
    private val phone = InstrumentationRegistry.getInstrumentation().uiAutomation
    private val pin = InstrumentationRegistry.getArguments().getString("pin")
    private val activity = "${app.packageName}/${MainActivity::class.java.name}"
    private val device = EntryPointAccessors.fromApplication<DebugDataGraph>(app).deviceAuthenticator()

    /** Up to Android 10 it is an activity of the settings, and stops ours. Later it is only drawn over the app. */
    private val hasPinScreen = Build.VERSION.SDK_INT <= Build.VERSION_CODES.Q

    @Before
    fun needsAPin() {
        assumeNotNull(pin)
        assertEquals("Set it first", Availability.AVAILABLE, device.availability())
    }

    @After
    fun putBack() {
        phone.setRotation(Surface.ROTATION_0)
        shell("input keyevent KEYCODE_HOME")
    }

    private fun shell(command: String): String =
        ParcelFileDescriptor.AutoCloseInputStream(phone.executeShellCommand(command)).use { String(it.readBytes()) }

    private fun focus() = shell("dumpsys window").lines().first { "mCurrentFocus" in it }.trim()

    private fun waitUntil(what: String, isDone: () -> Boolean) {
        val end = SystemClock.uptimeMillis() + WAIT_MILLIS
        while (!isDone()) {
            check(SystemClock.uptimeMillis() < end) { "$what: ${focus()}" }
            SystemClock.sleep(100)
        }
    }

    private fun ActivityScenario<MainActivity>.hasFocus(): Boolean {
        var hasFocus = false
        onActivity { hasFocus = it.hasWindowFocus() }
        return hasFocus
    }

    /** Asks, and waits until the prompt has taken the keys from the app and has drawn itself. */
    private fun ask(scenario: ActivityScenario<MainActivity>): Deferred<DeviceAuthResult> {
        waitUntil("The app is not in front") { scenario.hasFocus() }
        return ask()
    }

    private fun ask(): Deferred<DeviceAuthResult> {
        val asked = MainScope().async { device.authenticate("Unlock Norviq") }
        waitUntil("No prompt") { focus().let { "null" !in it && "MainActivity" !in it } }
        SystemClock.sleep(SETTLE_MILLIS)
        Log.i("DevicePrompt", "API ${Build.VERSION.SDK_INT}: ${focus()}")
        return asked
    }

    /** With the intent of the icon on the home screen, so that a tap there brings back this one and starts no other. */
    private fun launchAsIcon(): ActivityScenario<MainActivity> = ActivityScenario.launch(
        Intent(app, MainActivity::class.java).setAction(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
            .putExtra(SKIP_SPLASH, true)
    )

    private fun tapIcon() {
        shell(
            "am start -W -a android.intent.action.MAIN -c android.intent.category.LAUNCHER -f 0x10200000 -n $activity"
        )
    }

    private fun AccessibilityNodeInfo.pinField(): AccessibilityNodeInfo? =
        takeIf { it.isPassword } ?: (0 until childCount).firstNotNullOfOrNull { getChild(it)?.pinField() }

    /** A finger would tap the field. After a key, Android 8.0 begins at "Cancel", and Enter would press that. */
    private fun typePin() {
        var field: AccessibilityNodeInfo? = null
        waitUntil("No field for the PIN") {
            field = phone.rootInActiveWindow?.pinField()
            field != null
        }
        field?.performAction(AccessibilityNodeInfo.ACTION_CLICK)
        shell("input text $pin")
        shell("input keyevent KEYCODE_ENTER")
    }

    private fun assertEnds(expected: DeviceAuthResult, asked: Deferred<DeviceAuthResult>) =
        assertEquals(expected, runBlocking { withTimeout(WAIT_MILLIS) { asked.await() } })

    @Test
    fun thePinIsAYesAndBackIsNone() {
        launchAsIcon().use { scenario ->
            val first = ask(scenario)
            typePin()
            assertEnds(AUTHENTICATED, first)

            val second = ask(scenario)
            waitUntil("The prompt stays") {
                shell("input keyevent KEYCODE_BACK")
                SystemClock.sleep(SETTLE_MILLIS)
                second.isCompleted
            }
            assertEnds(FAILED, second)
        }
    }

    @Test
    fun leavingTheAppEndsTheQuestionUnlessThePinScreenCoversIt() {
        launchAsIcon().use { scenario ->
            val asked = ask(scenario)
            shell("input keyevent KEYCODE_HOME")
            SystemClock.sleep(SETTLE_MILLIS)
            Log.i("DevicePrompt", "Home: ended ${asked.isCompleted}, ${focus()}")
            if (!hasPinScreen) assertEnds(FAILED, asked)

            tapIcon()
            SystemClock.sleep(SETTLE_MILLIS)
            Log.i("DevicePrompt", "Back in the app: ended ${asked.isCompleted}, ${focus()}")
            val isStillThere = !asked.isCompleted && "MainActivity" !in focus()
            if (isStillThere) typePin()
            assertEnds(if (isStillThere) AUTHENTICATED else FAILED, asked)

            val next = ask(scenario)
            typePin()
            assertEnds(AUTHENTICATED, next)
        }
    }

    /** As a store or a notification opens the app: not as the icon does, so there is a second one, over the first. */
    @Test
    fun aSecondScreenOverThePinScreenCanAskAndTheFirstOneAfterIt() {
        assumeTrue(hasPinScreen)
        launchAsIcon().use { first ->
            val asked = ask(first)
            shell("input keyevent KEYCODE_HOME")
            SystemClock.sleep(SETTLE_MILLIS)
            assertFalse(asked.isCompleted)

            shell("am start -W -n $activity")
            assertEnds(FAILED, asked)
            waitUntil("No second screen") { "MainActivity" in focus() }
            assertEquals("Under the PIN screen", Lifecycle.State.CREATED, first.state)
            val next = ask()
            typePin()
            assertEnds(AUTHENTICATED, next)

            waitUntil("The second screen is not in front") { "MainActivity" in focus() }
            shell("input keyevent KEYCODE_BACK")
            waitUntil("The first PIN screen is gone") { "ConfirmLockPassword" in focus() }
            Log.i("DevicePrompt", "Back from the second screen: ${focus()}")
            typePin()
            val last = ask(first)
            typePin()
            assertEnds(AUTHENTICATED, last)
        }
    }

    @Test
    fun aTurnedPhoneEndsTheQuestionAndTheNextCanBeAsked() {
        launchAsIcon().use { scenario ->
            val asked = ask(scenario)
            phone.setRotation(Surface.ROTATION_90)
            SystemClock.sleep(SETTLE_MILLIS)
            Log.i("DevicePrompt", "Turned: ended ${asked.isCompleted}, ${focus()}")
            if (hasPinScreen) {
                // It is turned too, and the app only when it is back.
                assertFalse(asked.isCompleted)
                typePin()
            }
            assertEnds(FAILED, asked)

            val next = ask(scenario)
            typePin()
            assertEnds(AUTHENTICATED, next)
        }
    }

    private companion object {
        const val SETTLE_MILLIS = 1_500L
    }
}
