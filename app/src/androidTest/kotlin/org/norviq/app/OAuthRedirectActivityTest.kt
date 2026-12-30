package org.norviq.app

import android.app.ActivityManager
import android.content.Intent
import android.os.ParcelFileDescriptor.AutoCloseInputStream
import android.os.SystemClock
import androidx.core.net.toUri
import androidx.lifecycle.Lifecycle
import androidx.test.core.app.ActivityScenario
import androidx.test.platform.app.InstrumentationRegistry
import dagger.hilt.android.EntryPointAccessors
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Before
import org.junit.Test
import org.norviq.app.di.DebugOAuthGraph

private const val SETTLE_MILLIS = 1_000L

/** Which addresses Android brings to the app, from any app and any web page, and where the user is then. */
class OAuthRedirectActivityTest {
    private val phone = InstrumentationRegistry.getInstrumentation().uiAutomation
    private val redirects = EntryPointAccessors.fromApplication<DebugOAuthGraph>(app).redirects()

    @Before
    fun startWithoutAnAddress() {
        redirects.take()
    }

    private fun shell(command: String): String =
        AutoCloseInputStream(phone.executeShellCommand(command)).bufferedReader().use { it.readText() }

    private fun open(address: String) = shell("am start -a android.intent.action.VIEW -d $address")

    /** The activities of this app that Android has for it. */
    private fun opensFor(address: String): List<String> = app.packageManager
        .queryIntentActivities(Intent(Intent.ACTION_VIEW, address.toUri()), 0)
        .map { it.activityInfo }.filter { it.packageName == app.packageName }.map { it.name }

    private val manager = checkNotNull(app.getSystemService(ActivityManager::class.java))

    private fun tasks() = manager.appTasks.mapNotNull { it.taskInfo }.filter { it.numActivities > 0 }

    private fun endTasks() {
        manager.appTasks.forEach { it.finishAndRemoveTask() }
        waitUntil("A task is still there") { tasks().isEmpty() }
    }

    private fun isInFront() = shell("dumpsys window").lines().any { "mCurrentFocus" in it && "MainActivity" in it }

    private fun waitUntil(what: String, isDone: () -> Boolean) {
        val end = SystemClock.uptimeMillis() + WAIT_MILLIS
        while (!isDone()) {
            check(SystemClock.uptimeMillis() < end) { "$what: ${shell("dumpsys activity activities").take(2_000)}" }
            SystemClock.sleep(50)
        }
    }

    private fun ActivityScenario<MainActivity>.leave() {
        shell("input keyevent KEYCODE_HOME")
        waitUntil("The app is still there") { state == Lifecycle.State.CREATED }
    }

    @Test
    fun theAddressOfTheAppArrivesAndTheAppIsInFrontAgain() {
        val address = "${app.packageName}://oauth/callback?code=c&state=s"
        launchApp().use { scenario ->
            scenario.leave()

            open(address)

            waitUntil("The app is not in front") { scenario.state == Lifecycle.State.RESUMED }
            assertEquals(address.toUri(), redirects.take())
            assertEquals("Only the app is left, and once", listOf(1), tasks().map { it.numActivities })
            assertEquals("It does not keep the address", null, tasks().single().baseIntent.data)
        }
    }

    /** Neither process nor task was left. Android opens a second screen if the first was not begun as by the icon. */
    @Test
    fun theIconOpensNoSecondAppAfterAnAddressHasStartedIt() {
        endTasks()
        open("${app.packageName}://oauth/callback?code=c&state=s")
        waitUntil("The app has not started") { isInFront() }
        shell("input keyevent KEYCODE_HOME")
        waitUntil("The app is still there") { !isInFront() }

        shell(
            "am start -W -a android.intent.action.MAIN -c android.intent.category.LAUNCHER -f 0x10200000 " +
                "-n ${app.packageName}/org.norviq.app.MainActivity"
        )
        waitUntil("The app is not in front") { isInFront() }

        assertEquals(listOf(1), tasks().map { it.numActivities })
        assertEquals("It does not keep the address", null, tasks().single().baseIntent.data)
        endTasks()
    }

    @Test
    fun noOtherAddressDoes() {
        launchApp().use { scenario ->
            scenario.leave()
            listOf(
                // A bank comes back to this one on iOS.
                "${app.packageName}://oauth/bank-callback?code=c&state=s",
                "${app.packageName}://oauth/callback/more?code=c&state=s",
                "${app.packageName}://other/callback?code=c&state=s",
                // The scheme of the iOS app.
                "norviqa://oauth/callback?code=c&state=s"
            ).forEach { address ->
                assertEquals(address, emptyList<String>(), opensFor(address))
                open(address)
            }
            SystemClock.sleep(SETTLE_MILLIS)

            assertFalse(redirects.hasAddress)
            assertEquals(Lifecycle.State.CREATED, scenario.state)
            assertEquals(1, opensFor("${app.packageName}://oauth/callback?code=c&state=s").size)
        }
    }

    /** No filter is asked then. */
    @Test
    fun anAppThatNamesTheClassGetsNoFurtherWithAnotherAddress() {
        launchApp().use { scenario ->
            scenario.leave()

            shell(
                "am start -n ${app.packageName}/org.norviq.app.oauth.OAuthRedirectActivity -d norviqa://oauth/callback"
            )
            SystemClock.sleep(SETTLE_MILLIS)

            assertFalse(redirects.hasAddress)
            assertEquals(Lifecycle.State.CREATED, scenario.state)
        }
    }
}
