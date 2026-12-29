package org.norviq.core.designsystem

import android.content.ClipboardManager
import android.text.InputType
import android.view.View
import android.view.accessibility.AccessibilityNodeInfo
import android.view.inputmethod.EditorInfo
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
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
    private var masked: Boolean? by mutableStateOf(true)
    private val field get() = compose.onNodeWithTag("field")
    private val view get() = field.fetchSemanticsNode().root as View

    private fun showField(keyboardType: KeyboardType = KeyboardType.Unspecified) = show { Field(keyboardType) }

    @Composable
    private fun Field(keyboardType: KeyboardType = KeyboardType.Unspecified) {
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
    fun secretIsAlwaysAPasswordForAScreenReader() {
        var start by mutableStateOf(true)
        show { key(start) { Field() } }
        listOf(true, false).forEach {
            start = it
            listOf(it, !it, it).forEach { hidden ->
                masked = hidden
                compose.waitForIdle()
                if (hidden) assertSpokenAsAPassword() else assertTrue(spoken().isPassword)
            }
        }
        masked = false
        compose.waitForIdle()
        assertEquals("hunter2!", spoken().text.toString())
    }

    @Test
    fun ordinaryFieldIsNoPassword() {
        masked = null
        showField(KeyboardType.Email)
        assertFalse(spoken().isPassword)
        field.performClick()
        val email = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS
        assertEquals(email or InputType.TYPE_TEXT_FLAG_AUTO_CORRECT, keyboard().inputType)
    }

    private fun spoken() = view.accessibilityNodeProvider.createAccessibilityNodeInfo(field.fetchSemanticsNode().id)!!

    private fun assertSpokenAsAPassword() {
        assertEquals("••••••••", spoken().text.toString())
        assertTrue(spoken().isPassword)
        assertFalse("hunter2!" in spoken().toString())
    }

    @Test
    fun togglingKeepsTheTextTheCursorAndTheFocus() {
        showField()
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
        showField()
        field.performClick()
        select(0, 8)
        val offered = field.fetchSemanticsNode().config
        assertFalse(SemanticsActions.CopyText in offered || SemanticsActions.CutText in offered)
        assertNothingIsTaken()
    }

    @Test
    fun valueThatIsHiddenAgainCannotBeCopiedOrCut() {
        masked = false
        showField()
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

    /** Whatever the caller asks for, and also while the value is shown. */
    @Test
    fun keyboardNeverLearnsASecret() {
        var type by mutableStateOf(KeyboardType.Unspecified)
        show { key(type) { Field(type) } }
        mapOf(
            KeyboardType.Unspecified to PASSWORD,
            KeyboardType.Password to PASSWORD,
            KeyboardType.Text to PASSWORD,
            KeyboardType.Number to PIN,
            KeyboardType.NumberPassword to PIN
        ).forEach { (asked, expected) ->
            type = asked
            field.performClick()
            listOf(true, false).forEach {
                masked = it
                val info = keyboard()
                assertEquals("$asked, masked = $it", expected, info.inputType)
                assertNull("$asked, masked = $it", info.getInitialTextBeforeCursor(99, 0))
            }
        }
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
