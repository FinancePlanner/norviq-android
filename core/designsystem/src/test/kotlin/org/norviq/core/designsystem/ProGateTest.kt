package org.norviq.core.designsystem

import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.FocusManager
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusEvent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.norviq.core.designsystem.component.ProGate
import org.robolectric.annotation.Config

class ProGateTest : ComposeTest() {
    private var locked by mutableStateOf(true)
    private var upgrades = 0
    private var rowClicks = 0
    private var focused = false
    private val field = FocusRequester()
    private lateinit var focus: FocusManager

    private fun showGate(value: String = "€48,432.05") = show {
        focus = LocalFocusManager.current
        ProGate(locked, onUpgrade = { upgrades++ }, Modifier.testTag("gate")) {
            // A focus group of its own, as a list has: focus rules on its parent do not reach inside.
            Column(Modifier.fillMaxWidth().height(400.dp).onFocusEvent { focused = it.hasFocus }.focusGroup()) {
                Text(value, fontSize = 40.sp)
                Box(Modifier.fillMaxWidth().height(60.dp).clickable { rowClicks++ }) { Text("Row") }
                BasicTextField(rememberTextFieldState("note"), Modifier.focusRequester(field))
            }
        }
    }

    @Test
    fun openGateIsNotThere() {
        locked = false
        showGate()
        compose.onNodeWithText("Row").performClick()
        assertEquals(1, rowClicks)
        compose.onNodeWithText("€48,432.05").assertIsDisplayed()
        compose.onAllNodesWithText("Upgrade to Pro").assertCountEquals(0)
        compose.runOnIdle { field.requestFocus() }
        compose.runOnIdle { assertTrue(focused) }
    }

    @Test
    fun upgradeButtonWorks() {
        showGate()
        compose.onNodeWithText("Upgrade to Pro").assertCanBeTapped().performClick()
        assertEquals(1, upgrades)
    }

    @Test
    fun lockedContentIsNotSpoken() {
        showGate()
        listOf("€48,432.05", "Row", "note").forEach { compose.onAllNodesWithText(it).assertCountEquals(0) }
    }

    @Test
    fun touchOnLockedContentOffersTheUpgrade() {
        showGate()
        // The row, 60 px (30dp) below the figure.
        val row = Offset(40f, 160f)
        compose.onNodeWithTag("gate").performTouchInput {
            down(row)
            up()
        }
        assertEquals(0, rowClicks)
        assertEquals(1, upgrades)
    }

    @Test
    fun lockedContentTakesNoFocus() {
        showGate()
        compose.runOnIdle { runCatching { field.requestFocus() } }
        compose.runOnIdle { assertFalse(focused) }
        repeat(4) {
            compose.runOnIdle { focus.moveFocus(FocusDirection.Next) }
            compose.runOnIdle { assertFalse("after ${it + 1} moves", focused) }
        }
    }

    @Test
    fun lockingTakesTheFocusAway() {
        locked = false
        showGate()
        compose.runOnIdle { field.requestFocus() }
        compose.runOnIdle { assertTrue(focused) }
        locked = true
        compose.runOnIdle { assertFalse(focused) }
    }

    /** Two amounts look the same only if nothing of them is drawn. */
    @Test
    @Config(sdk = [30])
    fun withoutBlurNothingOfTheContentIsDrawn() {
        var value by mutableStateOf("€48,432.05")
        show { ProGate(true, {}, Modifier.testTag("gate")) { Text(value, Modifier.height(400.dp), fontSize = 40.sp) } }
        val before = pixels()
        value = "€11,111.11"
        assertTrue(before.contentEquals(pixels()))
    }

    private fun pixels(): IntArray {
        val image = compose.onNodeWithTag("gate").captureToImage().asAndroidBitmap()
        return IntArray(image.width * image.height).also {
            image.getPixels(it, 0, image.width, 0, 0, image.width, image.height)
        }
    }
}
