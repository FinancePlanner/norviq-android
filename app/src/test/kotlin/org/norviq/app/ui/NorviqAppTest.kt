package org.norviq.app.ui

import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.click
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTouchInput
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewmodel.compose.viewModel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotSame
import org.junit.Assert.assertSame
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.norviq.app.MainUiState
import org.norviq.app.Phase
import org.norviq.core.common.AppLanguage
import org.norviq.core.common.Appearance
import org.norviq.core.designsystem.theme.NorviqTheme
import org.robolectric.RobolectricTestRunner

private const val HALF_THE_FADE = 200L

@RunWith(RobolectricTestRunner::class)
class NorviqAppTest {
    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()
    private val pressed = mutableListOf<String>()
    private var state by mutableStateOf(phase(Phase.STORE_ERROR))

    /** As a screen of the signed-in user would have one. */
    class Portfolio : ViewModel() {
        var isCleared = false

        override fun onCleared() {
            isCleared = true
        }
    }

    private lateinit var portfolio: Portfolio

    /** What a screen keeps without a view model. */
    private lateinit var typed: String

    private fun phase(phase: Phase, sessionId: String? = null) =
        MainUiState(phase, Appearance.SYSTEM, AppLanguage.ENGLISH, sessionId = sessionId)

    private fun signedInAs(name: String) = phase(Phase.SIGNED_IN, "session of $name")

    private fun ComponentActivity.showTheApp() = setContent {
        NorviqTheme {
            NorviqApp(
                state = state,
                onReadAgain = { pressed += "again" },
                onSignOut = { pressed += "sign out" },
                onClearAppData = { pressed += "clear" },
                signedIn = { SignedIn() }
            )
        }
    }

    @Composable
    private fun SignedIn(current: Portfolio = viewModel()) {
        var text by rememberSaveable { mutableStateOf("") }
        val shown = text
        SideEffect {
            portfolio = current
            typed = shown
        }
        TextButton(
            onClick = {
                pressed += "portfolio"
                text += "x"
            }
        ) { Text("Portfolio") }
    }

    @Before
    fun showTheApp() {
        compose.activityRule.scenario.onActivity { it.showTheApp() }
    }

    private fun positionOf(text: String): Offset =
        compose.onNodeWithText(text).performScrollTo().fetchSemanticsNode().boundsInRoot.center

    /** Goes on to [next] and stops in the middle of the fade. */
    private fun fadeHalfwayTo(next: MainUiState) {
        compose.mainClock.autoAdvance = false
        compose.runOnUiThread { state = next }
        // Compose has to hear of it before the time goes on.
        compose.waitForIdle()
        compose.mainClock.advanceTimeBy(HALF_THE_FADE)
        compose.waitForIdle()
        val text = if (next.phase == Phase.SIGNED_IN) "Portfolio" else "Signed out"
        compose.onNodeWithText(text).assertExists("The fade has not begun")
    }

    private fun finishTheFade() {
        compose.mainClock.autoAdvance = true
        compose.waitForIdle()
    }

    /** By their places, as a finger does it: whatever is there gets the tap. */
    @Test
    fun aScreenThatFadesOutTakesNoTaps() {
        val buttons = listOf("Try again", "Sign out").map(::positionOf)

        fadeHalfwayTo(signedInAs("Alice"))
        buttons.forEach { compose.onRoot().performTouchInput { click(it) } }
        // What a screen reader would press.
        compose.onNodeWithText("Sign out").assertDoesNotExist()
        finishTheFade()
        assertEquals(emptyList<String>(), pressed)

        val button = compose.onNodeWithText("Portfolio").fetchSemanticsNode().boundsInRoot.center
        fadeHalfwayTo(phase(Phase.SIGNED_OUT))
        compose.onRoot().performTouchInput { click(button) }
        finishTheFade()
        assertEquals("Whichever screen it is", emptyList<String>(), pressed)
    }

    @Test
    fun aPressThatBeganBeforeTheFadeIsDropped() {
        val button = positionOf("Sign out")
        compose.onRoot().performTouchInput { down(button) }

        fadeHalfwayTo(signedInAs("Alice"))
        compose.onRoot().performTouchInput { up() }
        finishTheFade()

        assertEquals(emptyList<String>(), pressed)
    }

    @Test
    fun theScreenThatFadesInCanBePressedAtOnce() {
        fadeHalfwayTo(signedInAs("Alice"))
        compose.onNodeWithText("Portfolio").performTouchInput { click() }
        finishTheFade()

        assertEquals(listOf("portfolio"), pressed)
    }

    /** A dialog is a window of its own, above whatever keeps taps from the screen. */
    @Test
    fun theQuestionWhetherToClearTheDataGoesAsSoonAsTheSessionIsThere() {
        compose.runOnUiThread { state = state.copy(signOutFailed = true) }
        compose.onNodeWithText("Clear app data").performScrollTo().performClick()
        compose.onNodeWithText("Clear app data?").assertExists()

        fadeHalfwayTo(signedInAs("Alice"))

        compose.onNodeWithText("Clear app data?").assertDoesNotExist()
        finishTheFade()
        assertEquals(emptyList<String>(), pressed)
    }

    @Test
    fun aViewModelServesOneSessionOnly() {
        compose.runOnUiThread { state = signedInAs("Alice") }
        compose.onNodeWithText("Portfolio").performClick()
        compose.waitForIdle()
        val hers = portfolio
        assertEquals("x", typed)

        compose.runOnUiThread { state = signedInAs("Bob") }
        compose.waitForIdle()

        assertNotSame(hers, portfolio)
        assertEquals(true, hers.isCleared)
        assertEquals("", typed)
        assertEquals(false, portfolio.isCleared)

        val his = portfolio
        compose.runOnUiThread { state = phase(Phase.SIGNED_OUT) }
        compose.waitForIdle()
        assertEquals(true, his.isCleared)
    }

    /** Turning the phone, or another language. */
    @Test
    fun aViewModelOutlivesItsActivity() {
        compose.runOnUiThread { state = signedInAs("Alice") }
        compose.waitForIdle()
        val before = portfolio

        compose.activityRule.scenario.recreate()
        showTheApp()
        compose.waitForIdle()

        assertSame(before, portfolio)
        assertEquals(false, portfolio.isCleared)
    }
}
