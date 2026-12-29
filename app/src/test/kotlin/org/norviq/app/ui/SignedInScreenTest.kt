package org.norviq.app.ui

import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.unit.dp
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.norviq.app.MainUiState
import org.norviq.app.Phase
import org.norviq.core.common.AppEnvironment
import org.norviq.core.common.AppLanguage
import org.norviq.core.common.Appearance
import org.norviq.core.designsystem.theme.NorviqTheme
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

private const val FAILED = "You may still be signed in"

/** The windows above the tabs, and the way out. */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w360dp-h800dp-xhdpi")
class SignedInScreenTest {
    @get:Rule
    val compose = createComposeRule()
    private val pressed = mutableListOf<Any>()
    private var state by mutableStateOf(
        MainUiState(
            Phase.SIGNED_IN,
            Appearance.SYSTEM,
            AppLanguage.ENGLISH,
            AppEnvironment.STAGING,
            sessionId = "Alice"
        )
    )
    private val debug =
        DebugActions(
            environments = listOf(AppEnvironment.STAGING, AppEnvironment.PRODUCTION),
            onEnvironment = { pressed += it },
            onLanguage = { pressed += it },
            onAppearance = { pressed += it },
            onSignOut = { pressed += "sign out" }
        )

    private fun show(debug: DebugActions? = this.debug) = compose.setContent {
        NorviqTheme {
            NorviqApp(
                state = state,
                onReadAgain = {},
                onSignOut = {},
                onClearAppData = {},
                signedIn = { isLeaving ->
                    SignedInScreen(state, isLeaving, debug, onDismissSignOutFailure = { pressed += "seen" }) { open ->
                        if (open != null) TextButton(open) { Text("Open the menu") } else Text("No menu")
                    }
                }
            )
        }
    }

    private fun showMenu() {
        show()
        compose.onNodeWithText("Open the menu").performClick()
        compose.waitForIdle()
    }

    private fun option(text: String) = compose.onNode(
        hasText(text) and SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.RadioButton)
    ).performScrollTo()

    @Test
    fun theMenuShowsWhatIsChosenAndTakesAnother() {
        showMenu()
        listOf("Staging", "English", "System").forEach { option(it).assertIsSelected() }
        compose.onNodeWithText("Local").assertDoesNotExist()

        listOf("Production", "Português (Portugal)", "Dark").forEach {
            option(it).assertHeightIsAtLeast(48.dp).performClick()
        }
        compose.onNodeWithText("Sign out").performScrollTo().performClick()

        assertEquals(
            listOf(AppEnvironment.PRODUCTION, AppLanguage.PORTUGUESE_PT, Appearance.DARK, "sign out"),
            pressed
        )
    }

    @Test
    fun nothingCanBeChosenWhileTheUserIsBeingSignedOut() {
        showMenu()
        compose.onNodeWithText("Sign out").performScrollTo().assertIsEnabled()

        state = state.copy(isWorking = true)

        listOf("Production", "Português (Portugal)", "Dark").forEach { option(it).assertIsNotEnabled() }
        compose.onNodeWithText("Sign out").performScrollTo().assertIsNotEnabled()
    }

    /** It is a window of its own. What fades out below it cannot keep the next user from pressing what is in it. */
    @Test
    fun theMenuClosesAsSoonAsTheSessionEnds() {
        listOf(state.copy(phase = Phase.SIGNED_OUT, sessionId = null), state.copy(sessionId = "Bob")).forEach { next ->
            val alice = state
            if (pressed.isEmpty()) showMenu() else compose.onNodeWithText("Open the menu").performClick()
            pressed += "opened"
            compose.onNodeWithText("Debug menu").assertExists()

            compose.mainClock.autoAdvance = false
            compose.runOnUiThread { state = next }
            compose.waitForIdle()
            compose.mainClock.advanceTimeBy(100)
            compose.waitForIdle()

            compose.onNodeWithText("Debug menu").assertDoesNotExist()
            compose.mainClock.autoAdvance = true
            compose.waitForIdle()
            compose.onNodeWithText("Debug menu").assertDoesNotExist()
            compose.runOnUiThread { state = alice }
            compose.waitForIdle()
            compose.onNodeWithText("Debug menu").assertDoesNotExist()
        }
    }

    @Test
    fun aReleaseHasNoMenu() {
        show(debug = null)
        compose.onNodeWithText("No menu").assertExists()
    }

    @Test
    fun whoCannotBeSignedOutIsToldUntilTheyHaveSeenIt() {
        show()
        compose.onNodeWithText(FAILED).assertDoesNotExist()

        state = state.copy(signOutFailed = true)
        compose.onNodeWithText(FAILED).assertExists()
        compose.onNodeWithText("OK").performClick()
        assertEquals(listOf<Any>("seen"), pressed)

        compose.mainClock.autoAdvance = false
        compose.runOnUiThread { state = state.copy(sessionId = "Bob") }
        compose.waitForIdle()
        compose.mainClock.advanceTimeBy(100)
        compose.waitForIdle()
        assertEquals("Hers, not his", 1, compose.onAllNodes(hasText(FAILED)).fetchSemanticsNodes().size)
        compose.mainClock.autoAdvance = true
    }

    @Test
    fun testersSeeTheEnvironmentAndThatChangingItHasFailed() {
        var environment by mutableStateOf<AppEnvironment?>(null)
        var hasFailed by mutableStateOf(true)
        compose.setContent {
            NorviqTheme {
                SignedOutScreen(isLeaving = false, environment = environment, environmentFailed = hasFailed)
            }
        }
        val failure = compose.onNodeWithText("changing the environment is taking too long", substring = true)
        failure.assertDoesNotExist()
        compose.onNodeWithText("Environment", substring = true).assertDoesNotExist()

        environment = AppEnvironment.STAGING
        compose.onNodeWithText("Environment: Staging").assertExists()
        failure.assertExists()

        hasFailed = false
        failure.assertDoesNotExist()
    }

    @Test
    fun onlyADebugBuildHasAWayInWithoutAnAccount() {
        var title by mutableStateOf<Int?>(null)
        compose.setContent {
            NorviqTheme { SignedOutScreen(isLeaving = false, signInTitle = title, onSignIn = { pressed += "in" }) }
        }
        compose.onNodeWithText("Signed out").assertExists()
        assertEquals(0, compose.onAllNodes(hasText("Sign out")).fetchSemanticsNodes().size)

        title = org.norviq.app.R.string.app_sign_out
        compose.onNodeWithText("Sign out").performClick()

        assertEquals(listOf<Any>("in"), pressed)
    }
}
