package org.norviq.core.designsystem

import android.content.ClipboardManager
import android.text.InputType
import android.view.View
import android.view.accessibility.AccessibilityNodeInfo
import android.view.inputmethod.EditorInfo
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.KeyboardType
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.norviq.core.designsystem.component.NorviqTextField
import org.robolectric.RuntimeEnvironment

private const val PASSWORD = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
private const val PIN = InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_VARIATION_PASSWORD

class MaskedFieldTest : ComposeTest() {
    private var value by mutableStateOf("hunter2!")
    private var masked by mutableStateOf(true)
    private val field get() = compose.onNodeWithTag("field")
    private val view get() = field.fetchSemanticsNode().root as View

    private fun showField(keyboardType: KeyboardType = KeyboardType.Unspecified) = show {
        NorviqTextField(
            value,
            { value = it },
            label = "Password",
            modifier = Modifier.testTag("field"),
            keyboardOptions = KeyboardOptions(keyboardType = keyboardType),
            masked = masked
        )
    }

    @Test
    fun maskedValueIsNeitherDrawnNorSpoken() {
        showField()
        assertSpokenAsAPassword()
        val drawn = pixelsOf("field")
        value = "Secret:)"
        assertArrayEquals(drawn, pixelsOf("field"))
    }

    /** Compose alone goes on telling a screen reader what the field was at first. */
    @Test
    fun valueThatIsHiddenAgainIsAPasswordAgain() {
        masked = false
        showField(KeyboardType.Password)
        masked = true
        compose.waitForIdle()
        assertSpokenAsAPassword()
    }

    private fun assertSpokenAsAPassword() {
        val spoken = view.accessibilityNodeProvider.createAccessibilityNodeInfo(field.fetchSemanticsNode().id)!!
        assertEquals("••••••••", spoken.text.toString())
        assertTrue(spoken.isPassword)
        assertFalse("hunter2!" in spoken.toString())
    }

    @Test
    fun togglingKeepsTheTextTheCursorAndTheFocus() = assertTogglingKeepsAll(KeyboardType.Password)

    @Test
    fun togglingKeepsAllWhenTheKeyboardChangesToo() = assertTogglingKeepsAll(KeyboardType.Unspecified)

    private fun assertTogglingKeepsAll(keyboardType: KeyboardType) {
        showField(keyboardType)
        field.performClick()
        select(3, 3)
        listOf(false, true, false).forEach {
            masked = it
            compose.waitForIdle()
            field.assertIsFocused()
            assertEquals(TextRange(3), field.fetchSemanticsNode().config[SemanticsProperties.TextSelectionRange])
        }
        assertEquals("hunter2!", value)
        field.performTextInput("-")
        assertEquals("hun-ter2!", value)
    }

    @Test
    fun maskedValueCannotBeCopiedOrCut() {
        showField(KeyboardType.Password)
        field.performClick()
        select(0, 8)
        val offered = field.fetchSemanticsNode().config
        assertFalse(SemanticsActions.CopyText in offered || SemanticsActions.CutText in offered)
        assertNothingIsTaken()
    }

    @Test
    fun valueThatIsHiddenAgainCannotBeCopiedOrCut() {
        masked = false
        showField(KeyboardType.Password)
        field.performClick()
        select(0, 8)
        masked = true
        compose.waitForIdle()
        assertNothingIsTaken()
    }

    /** Copying takes its time, so the same steps on a value that is shown come after it, and theirs is all there is. */
    private fun assertNothingIsTaken() {
        val clipboard = RuntimeEnvironment.getApplication().getSystemService(ClipboardManager::class.java)
        val taken = mutableSetOf<String>()
        clipboard.addPrimaryClipChangedListener { taken += clipboard.primaryClip!!.getItemAt(0).text.toString() }
        takeEveryWay()
        assertEquals("hunter2!", value)

        value = "in clear"
        masked = false
        compose.waitForIdle()
        takeEveryWay()
        compose.waitUntil { taken.isNotEmpty() }
        assertEquals(setOf("in clear"), taken)
    }

    /** With a screen reader, and as a keyboard with a clipboard does. */
    private fun takeEveryWay() {
        val id = field.fetchSemanticsNode().id
        listOf(AccessibilityNodeInfo.ACTION_COPY, AccessibilityNodeInfo.ACTION_CUT).forEach {
            view.accessibilityNodeProvider.performAction(id, it, null)
        }
        view.onCreateInputConnection(EditorInfo()).performContextMenuAction(android.R.id.cut)
        compose.waitForIdle()
    }

    @Test
    fun keyboardLearnsNothingFromAMaskedValue() {
        showField()
        field.performClick()
        val info = keyboard()
        assertEquals(PASSWORD, info.inputType)
        assertNull(info.getInitialTextBeforeCursor(99, 0))
    }

    /** Otherwise the keyboard would change under the finger, and learn the password from there on. */
    @Test
    fun keyboardStaysAPasswordKeyboardWhenTheValueIsShown() {
        showField(KeyboardType.Password)
        field.performClick()
        assertEquals(PASSWORD, keyboard().inputType)
        masked = false
        assertEquals(PASSWORD, keyboard().inputType)
    }

    @Test
    fun maskedPinKeepsItsDigits() {
        showField(KeyboardType.NumberPassword)
        field.performClick()
        assertEquals(PIN, keyboard().inputType)
    }

    private fun keyboard() = EditorInfo().also {
        compose.waitForIdle()
        view.onCreateInputConnection(it)
    }

    private fun select(start: Int, end: Int) {
        field.performSemanticsAction(SemanticsActions.SetSelection) { it(start, end, false) }
        compose.waitForIdle()
    }
}
