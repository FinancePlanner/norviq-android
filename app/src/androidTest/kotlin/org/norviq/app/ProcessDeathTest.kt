package org.norviq.app

import android.accessibilityservice.AccessibilityService.GLOBAL_ACTION_BACK
import android.app.ActivityManager
import android.content.Intent
import android.os.ParcelFileDescriptor.AutoCloseInputStream
import android.os.Process
import android.os.SystemClock
import android.view.accessibility.AccessibilityNodeInfo
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import org.norviq.app.probe.SavedStateActivity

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
        useTwoTabs()

        dieInTheBackground()
        open()

        assertBothTabsAreAsTheyWere()
    }

    /** What a tab has saved goes with it twice, though its screens were never shown in between. */
    @Test
    fun aTabThatWasNotOpenedIsStillThereAfterTheSecondTime() {
        press("Session A")
        useTwoTabs()

        repeat(2) {
            dieInTheBackground()
            open()
            await("MARKETS on screen 1", "MARKETS in view model 1")
        }

        assertBothTabsAreAsTheyWere()
    }

    @Test
    fun nothingComesBackAfterSigningOut() {
        press("Session A")
        useTwoTabs()
        // What is saved now has to go too.
        goHome()
        open()
        await("MARKETS on screen 1")

        press("End session")
        await("Signed out")
        dieInTheBackground()
        open()
        await("Signed out")
        press("Session A")

        assertNothingIsOpen()
    }

    @Test
    fun theNextSessionKeepsItsOwnStateOnly() {
        press("Session A")
        useTwoTabs()
        press("Session B")
        assertNothingIsOpen()
        openRow("Plan", "Goals")
        count("GOALS", 1)

        dieInTheBackground()
        open()

        await("GOALS on screen 1", "GOALS in view model 1")
        assertEquals("Plan", selectedTab())
        press("Session A")
        assertNothingIsOpen()
    }

    @Test
    fun nothingComesBackFromASessionThatEndedWhileTheAppWasNotRunning() {
        press("Session A")
        useTwoTabs()
        dieInTheBackground()
        runBlocking { graph.tokenStore().clear() }

        open()
        await("Signed out")
        press("Session A")

        assertNothingIsOpen()
    }

    /** Leaves Plan with a screen that has counted to 3, and More open with one that has counted to 1. */
    private fun useTwoTabs() {
        openRow("Plan", "Goals")
        count("GOALS", 3)
        openRow("More", "Markets")
        count("MARKETS", 1)
    }

    private fun assertBothTabsAreAsTheyWere() {
        await("MARKETS on screen 1", "MARKETS in view model 1")
        assertEquals("More", selectedTab())
        press("Plan")
        await("GOALS on screen 3", "GOALS in view model 3")
        device.performGlobalAction(GLOBAL_ACTION_BACK)
        await("Your future")
    }

    private fun assertNothingIsOpen() {
        await("Coming in a later build")
        assertEquals("Today", selectedTab())
        openRow("Plan", "Goals")
        await("GOALS on screen 0", "GOALS in view model 0")
        // Compose does not let a screen reader press the tab that is open.
        device.performGlobalAction(GLOBAL_ACTION_BACK)
        await("Your future")
        press("More")
        await("Intelligence")
        press("Today")
        await("Coming in a later build")
    }

    /** The heading of the section is called Goals too, but only the row can be pressed. */
    private fun openRow(tab: String, row: String) {
        press(tab)
        waitFor("$tab to open") { selectedTab() == tab }
        press(row)
    }

    private fun selectedTab(): String? =
        nodes().firstOrNull { it.isSelected }?.let { tab -> nodes(tab).firstNotNullOfOrNull { it.text?.toString() } }

    private fun open() = app.startActivity(
        Intent(app, SavedStateActivity::class.java).putExtra(SKIP_SPLASH, true).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    )

    private fun count(screen: String, times: Int) = repeat(times) {
        press("$screen on screen $it")
        press("$screen in view model $it")
        await("$screen on screen ${it + 1}", "$screen in view model ${it + 1}")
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

    private fun press(text: String) = waitFor("'$text' to press") {
        nodes().filter { it.text?.toString() == text }.any { node ->
            generateSequence(node) { it.parent }.firstOrNull { it.refresh() && it.isClickable }
                ?.performAction(AccessibilityNodeInfo.ACTION_CLICK) == true
        }
    }

    private fun await(vararg texts: String) = waitFor(texts.joinToString()) { texts().containsAll(texts.asList()) }

    /**
     * The Compose rule does not reach into another process, but what a screen reader gets does. Android keeps a copy of
     * it here, which can miss a change, so each node is asked for anew.
     */
    private fun nodes(from: AccessibilityNodeInfo? = device.rootInActiveWindow): List<AccessibilityNodeInfo> =
        if (from?.refresh() == true) {
            listOf(from) + (0 until from.childCount).flatMap { index -> from.getChild(index)?.let(::nodes).orEmpty() }
        } else {
            emptyList()
        }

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
