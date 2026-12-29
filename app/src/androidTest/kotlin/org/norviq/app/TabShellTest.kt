package org.norviq.app

import android.accessibilityservice.AccessibilityService.GLOBAL_ACTION_BACK
import android.content.res.Configuration
import android.view.Surface
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.click
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isHeading
import androidx.compose.ui.test.isSelectable
import androidx.compose.ui.test.junit4.v2.createEmptyComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTouchInput
import androidx.test.core.app.ActivityScenario
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.norviq.core.common.AppEnvironment
import org.norviq.core.common.AppLanguage
import org.norviq.core.common.Appearance
import org.norviq.core.network.userId

/** The app as it is, from "Enter shell" on. */
@OptIn(ExperimentalTestApi::class)
class TabShellTest {
    @get:Rule
    val compose = createEmptyComposeRule()
    private val device = InstrumentationRegistry.getInstrumentation().uiAutomation
    private val settings = graph.settings()
    private lateinit var activity: ActivityScenario<MainActivity>

    @Before
    fun enterTheShell() {
        startAnew()
        activity = launchApp()
        // Android itself brings back the rotation of an earlier run when it returns from the home screen.
        device.setRotation(Surface.ROTATION_0)
        activity.await { orientation == Configuration.ORIENTATION_PORTRAIT }
        awaitText("Signed out")
        compose.onNodeWithText("Enter shell").performClick()
        awaitTitle("Today")
    }

    @After
    fun leave() {
        device.setRotation(Surface.ROTATION_0)
        activity.close()
        startAnew()
    }

    private fun startAnew() = runBlocking {
        graph.tokenStore().clear()
        settings.setLanguage(AppLanguage.ENGLISH)
        settings.setAppearance(Appearance.SYSTEM)
        settings.setEnvironment(AppEnvironment.LOCAL)
    }

    private fun awaitText(text: String) = compose.waitUntilExactlyOneExists(hasText(text), WAIT_MILLIS)

    private fun awaitTitle(title: String) =
        compose.waitUntilExactlyOneExists(hasText(title) and isHeading(), WAIT_MILLIS)

    private fun tab(title: String) = compose.onNode(hasText(title) and isSelectable())

    private fun open(tab: String, row: String) {
        tab(tab).performClick()
        awaitTitle(tab)
        compose.onNode(hasText(row) and hasClickAction()).performScrollTo().performClick()
    }

    private fun back() = check(device.performGlobalAction(GLOBAL_ACTION_BACK))

    private fun session() = runBlocking { graph.tokenStore().read() }

    @Test
    fun theFiveTabsAndTheWayBack() {
        assertEquals(5, compose.onAllNodes(isSelectable()).fetchSemanticsNodes().size)
        open("Plan", "Tax strategy")
        awaitTitle("Tax strategy")
        compose.onNodeWithText("Coming in a later build").assertExists()

        back()
        awaitTitle("Plan")
        back()
        awaitTitle("Today")
        tab("Today").assertIsSelected()
    }

    @Test
    fun everyTabKeepsItsStackAndItsOwnTapGoesToTheRoot() {
        open("Plan", "Tax strategy")
        awaitTitle("Tax strategy")
        open("More", "Markets")
        awaitTitle("Markets")
        tab("Plan").performClick()
        awaitTitle("Tax strategy")
        tab("Plan").performClick()
        awaitTitle("Plan")
        tab("More").performClick()
        awaitTitle("Markets")
    }

    /** The second tap comes while the screen is still fading out. */
    @Test
    fun twoQuickTapsOnTheArrowGoBackOnce() {
        open("Plan", "Tax strategy")
        awaitTitle("Tax strategy")

        compose.onNodeWithContentDescription("Back").performTouchInput {
            click()
            advanceEventTime(60)
            click()
        }

        awaitTitle("Plan")
        tab("Plan").assertIsSelected()
    }

    @Test
    fun marketBriefIsOnToday() {
        open("More", "Market brief")
        awaitTitle("Today")
        tab("Today").assertIsSelected()
    }

    private fun isAtTheBottom() = compose.onAllNodes(isSelectable()).fetchSemanticsNodes()
        .map { it.boundsInRoot.top }.distinct().size == 1

    @Test
    fun onItsSideThePhoneHasARailAndTheSameScreen() {
        assertEquals(true, isAtTheBottom())
        open("Plan", "Tax strategy")
        awaitTitle("Tax strategy")

        device.setRotation(Surface.ROTATION_90)
        activity.await { orientation == Configuration.ORIENTATION_LANDSCAPE }

        awaitTitle("Tax strategy")
        assertEquals(false, isAtTheBottom())
        tab("Plan").performScrollTo().assertIsSelected()
    }

    // The debug menu.

    private fun openMenu(tab: String = "More", version: String = "Version") {
        tab(tab).performClick()
        awaitTitle(tab)
        compose.onNode(hasText(version, substring = true) and hasLongClick()).performScrollTo()
            .performSemanticsAction(SemanticsActions.OnLongClick)
    }

    private fun hasLongClick() = SemanticsMatcher.keyIsDefined(SemanticsActions.OnLongClick)

    private fun choose(option: String) = compose.onNodeWithText(option).performScrollTo().performClick()

    @Test
    fun anotherLanguageOrThemeKeepsTheTabAndEveryStack() {
        open("Plan", "Tax strategy")
        awaitTitle("Tax strategy")
        openMenu()
        awaitText("Debug menu")

        choose("Português (Portugal)")
        activity.await { locales[0].toLanguageTag() == "pt-PT" }
        awaitText("Menu de testes")
        choose("Escuro")
        compose.waitUntil(WAIT_MILLIS) { settings.settings.value.appearance == Appearance.DARK }
        back()
        compose.waitUntilDoesNotExist(hasText("Menu de testes"), WAIT_MILLIS)

        tab("Mais").assertIsSelected()
        tab("Plano").performClick()
        awaitTitle("Estratégia fiscal")
    }

    @Test
    fun signingOutEndsTheSessionAndTheNextOneIsNew() {
        val first = checkNotNull(session())
        open("Plan", "Tax strategy")
        openMenu()

        choose("Sign out")

        awaitText("Signed out")
        compose.onNodeWithText("Debug menu").assertDoesNotExist()
        assertNull(session())
        compose.onNodeWithText("Enter shell").performClick()
        awaitTitle("Today")
        tab("Plan").performClick()
        awaitTitle("Plan")
        val second = checkNotNull(session())
        assertNotEquals(first.sessionId, second.sessionId)
        assertNotEquals(first.userId, second.userId)
    }

    @Test
    fun anotherEnvironmentEndsTheSession() {
        openMenu()

        choose("Staging")

        awaitText("Signed out")
        assertEquals("Before anybody can sign in", AppEnvironment.STAGING, settings.settings.value.environment)
        assertNull(session())
        compose.onNodeWithText("Environment: Staging").assertExists()
        compose.onNodeWithText("Enter shell").performClick()
        awaitTitle("Today")
        assertEquals(AppEnvironment.STAGING, session()?.environment)
    }
}
