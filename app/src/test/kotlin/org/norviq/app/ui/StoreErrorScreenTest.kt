package org.norviq.app.ui

import android.app.Dialog
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.norviq.core.designsystem.theme.NorviqTheme
import org.robolectric.RobolectricTestRunner
import org.robolectric.shadows.ShadowDialog

@RunWith(RobolectricTestRunner::class)
class StoreErrorScreenTest {
    @get:Rule
    val compose = createComposeRule()
    private val pressed = mutableListOf<String>()

    private fun show(isWorking: Boolean = false, signOutFailed: Boolean = false, clearFailed: Boolean = false) =
        compose.setContent {
            NorviqTheme {
                StoreErrorScreen(
                    isWorking = isWorking,
                    signOutFailed = signOutFailed,
                    clearFailed = clearFailed,
                    isLeaving = false,
                    onReadAgain = { pressed += "again" },
                    onSignOut = { pressed += "sign out" },
                    onClearAppData = { pressed += "clear" }
                )
            }
        }

    private fun press(text: String) = compose.onNodeWithText(text).performScrollTo().assertIsEnabled().performClick()

    @Test
    fun offersToTryAgainAndToSignOut() {
        show()
        press("Try again")
        press("Sign out")

        assertEquals(listOf("again", "sign out"), pressed)
        compose.onNodeWithText("Clear app data").assertDoesNotExist()
    }

    @Test
    fun offersToClearTheDataOnceSigningOutHasFailed() {
        show(signOutFailed = true)
        compose.onNodeWithText(
            "Signing out didn't work either.",
            substring = true
        ).performScrollTo().assertIsDisplayed()
        press("Clear app data")
        compose.onNodeWithText("Clear data").performClick()
        press("Sign out")

        assertEquals(listOf("clear", "sign out"), pressed)
    }

    @Test
    fun asksBeforeItClearsTheData() {
        show(signOutFailed = true)

        press("Clear app data")
        compose.onNodeWithText("Clear app data?").assertIsDisplayed()
        assertEquals("Not yet", emptyList<String>(), pressed)

        compose.onNodeWithText("Cancel").performClick()
        compose.onNodeWithText("Clear app data?").assertDoesNotExist()
        assertEquals(emptyList<String>(), pressed)

        press("Clear app data")
        compose.onNodeWithText("Clear data").performClick()
        compose.onNodeWithText("Clear app data?").assertDoesNotExist()
        assertEquals(listOf("clear"), pressed)
    }

    @Test
    fun saysSoWhenAndroidRefusesToClearTheData() {
        show(signOutFailed = true, clearFailed = true)

        compose.onNodeWithText("Android didn't clear the app's data.", substring = true).performScrollTo()
            .assertIsDisplayed()
        compose.onNodeWithText("Clear app data").performScrollTo().assertIsEnabled()
    }

    /** Behind a read that is stuck, trying again and signing out take 15 seconds to give up. */
    @Test
    fun saysSoWhenItsWorkTakesLong() {
        compose.mainClock.autoAdvance = false
        show(isWorking = true)
        compose.mainClock.advanceTimeBy(1_900)
        compose.onNodeWithText("This is taking longer than usual…").assertDoesNotExist()

        compose.mainClock.advanceTimeBy(200)
        compose.onNodeWithText("This is taking longer than usual…").assertExists()
    }

    @Test
    fun nothingCanBePressedWhileItWorks() {
        show(isWorking = true, signOutFailed = true)

        listOf("Try again", "Sign out", "Clear app data").forEach {
            compose.onNodeWithText(it).assertIsNotEnabled()
        }
    }

    /** Android ended the process while the question was there. The next one knows nothing of a failed sign-out. */
    @Test
    fun theQuestionDoesNotComeBackByItselfInTheNextProcess() {
        val process = StateRestorationTester(compose)
        var failedAtTheStart = true
        lateinit var signOutFailed: MutableState<Boolean>
        process.setContent {
            signOutFailed = remember { mutableStateOf(failedAtTheStart) }
            NorviqTheme {
                StoreErrorScreen(
                    isWorking = false,
                    signOutFailed = signOutFailed.value,
                    clearFailed = false,
                    isLeaving = false,
                    onReadAgain = {},
                    onSignOut = {},
                    onClearAppData = { pressed += "clear" }
                )
            }
        }
        press("Clear app data")
        // Turning the phone does not answer it.
        process.emulateSavedInstanceStateRestore()
        compose.onNodeWithText("Clear app data?").assertIsDisplayed()

        failedAtTheStart = false
        ShadowDialog.reset()
        process.emulateSavedInstanceStateRestore()
        assertEquals("Not for a moment either", emptyList<Dialog>(), ShadowDialog.getShownDialogs())
        compose.onNodeWithText("We can't open your session").assertExists()
        compose.onNodeWithText("Clear app data").assertDoesNotExist()

        compose.runOnUiThread { signOutFailed.value = true }
        compose.waitForIdle()
        compose.onNodeWithText("Clear app data?").assertDoesNotExist()
        press("Clear app data")
        compose.onNodeWithText("Clear app data?").assertIsDisplayed()
    }
}
