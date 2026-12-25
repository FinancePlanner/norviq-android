package org.norviq.app.ui

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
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

@RunWith(RobolectricTestRunner::class)
class StoreErrorScreenTest {
    @get:Rule
    val compose = createComposeRule()
    private val pressed = mutableListOf<String>()

    private fun show(isWorking: Boolean = false, signOutFailed: Boolean = false) = compose.setContent {
        NorviqTheme {
            StoreErrorScreen(
                isWorking = isWorking,
                signOutFailed = signOutFailed,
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
        press("Sign out")

        assertEquals(listOf("clear", "sign out"), pressed)
    }

    @Test
    fun nothingCanBePressedWhileItWorks() {
        show(isWorking = true, signOutFailed = true)

        listOf("Try again", "Sign out", "Clear app data").forEach {
            compose.onNodeWithText(it).assertIsNotEnabled()
        }
    }
}
