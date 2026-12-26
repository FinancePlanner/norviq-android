package org.norviq.app

import android.app.ActivityManager
import android.content.Intent
import android.os.ParcelFileDescriptor.AutoCloseInputStream
import android.os.Process
import android.os.SystemClock
import android.view.accessibility.AccessibilityNodeInfo
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.norviq.app.probe.SavedStateActivity

private const val WAIT_MILLIS = 20_000L
private const val POLL_MILLIS = 50L

/**
 * Android ends the process of an app in the background and later gives the next one what the last had saved. Making the
 * activity anew in the same process does not show all that can go wrong then: an object can have another hash there.
 */
class ProcessDeathTest {
    private val device = InstrumentationRegistry.getInstrumentation().uiAutomation
    private val android = checkNotNull(app.getSystemService(ActivityManager::class.java))

    @Before
    fun startSignedOut() {
        end()
        runBlocking { graph.tokenStore().clear() }
        open()
        await("Signed out")
    }

    @After
    fun end() {
        android.appTasks.filter { it.taskInfo?.baseIntent?.component?.className == PROBE }
            .forEach { it.finishAndRemoveTask() }
        process()?.let(::kill)
        runBlocking { graph.tokenStore().clear() }
    }

    @Test
    fun aSessionGoesOnWhereItWas() {
        press("Session A")
        count(3)

        dieInTheBackground()
        open()

        await("On screen 3", "In view model 3")
    }

    @Test
    fun nothingComesBackAfterSigningOut() {
        press("Session A")
        count(3)
        // What is saved now has to go too.
        goHome()
        open()
        await("On screen 3", "In view model 3")

        press("End session")
        await("Signed out")
        dieInTheBackground()
        open()
        await("Signed out")
        press("Session A")

        await("On screen 0", "In view model 0")
    }

    @Test
    fun theNextSessionKeepsItsOwnStateOnly() {
        press("Session A")
        count(3)
        press("Session B")
        await("On screen 0", "In view model 0")
        count(1)

        dieInTheBackground()
        open()

        await("On screen 1", "In view model 1")
        press("Session A")
        await("On screen 0", "In view model 0")
    }

    @Test
    fun nothingComesBackFromASessionThatEndedWhileTheAppWasNotRunning() {
        press("Session A")
        count(3)
        dieInTheBackground()
        runBlocking { graph.tokenStore().clear() }

        open()
        await("Signed out")
        press("Session A")

        await("On screen 0", "In view model 0")
    }

    private fun open() = app.startActivity(
        Intent(app, SavedStateActivity::class.java).putExtra(SKIP_SPLASH, true).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    )

    private fun count(times: Int) = repeat(times) {
        press("On screen $it")
        press("In view model $it")
        await("On screen ${it + 1}", "In view model ${it + 1}")
    }

    /** Until Android has what the activity saved. */
    private fun goHome() {
        shell("input keyevent KEYCODE_HOME")
        waitFor("the activity to be stopped") {
            val record = shell("dumpsys activity activities").substringAfter("* Hist", "").split("* Hist")
                .firstOrNull { PROBE.substringAfterLast('.') in it.lineSequence().first() }.orEmpty()
            "state=STOPPED" in record && "aveState=true" in record
        }
    }

    private fun dieInTheBackground() {
        goHome()
        kill(checkNotNull(process()))
    }

    private fun kill(pid: Int) {
        Process.killProcess(pid)
        waitFor("the process to end") { process() != pid }
    }

    private fun process(): Int? = android.runningAppProcesses.orEmpty()
        .firstOrNull { it.processName == "${app.packageName}:probe" }?.pid

    private fun press(text: String) {
        waitFor("'$text' to press") {
            var node = nodes().firstOrNull { it.text?.toString() == text }
            while (node != null && !node.isClickable) node = node.parent
            node?.performAction(AccessibilityNodeInfo.ACTION_CLICK) == true
        }
    }

    private fun await(vararg texts: String) = waitFor(texts.joinToString()) { texts().containsAll(texts.asList()) }

    /** The Compose rule does not reach into another process, but what a screen reader gets does. */
    private fun nodes(from: AccessibilityNodeInfo? = device.rootInActiveWindow): List<AccessibilityNodeInfo> =
        if (from == null) emptyList() else listOf(from) + (0 until from.childCount).flatMap { nodes(from.getChild(it)) }

    private fun texts() = nodes().mapNotNull { it.text?.toString() }

    private fun waitFor(what: String, isThere: () -> Boolean) {
        val end = SystemClock.uptimeMillis() + WAIT_MILLIS
        while (!isThere()) {
            check(SystemClock.uptimeMillis() < end) { "Waited in vain for $what. There is: ${texts()}" }
            SystemClock.sleep(POLL_MILLIS)
        }
    }

    private fun shell(command: String): String =
        AutoCloseInputStream(device.executeShellCommand(command)).bufferedReader().use { it.readText() }

    private companion object {
        val PROBE: String = SavedStateActivity::class.java.name
    }
}
