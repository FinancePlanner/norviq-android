package org.norviq.core.designsystem

import android.view.View
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.SemanticsPropertyKey
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.assertTouchHeightIsEqualTo
import androidx.compose.ui.test.isHeading
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performImeAction
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.norviq.core.common.Appearance
import org.norviq.core.designsystem.component.ChartRange
import org.norviq.core.designsystem.component.ErrorRetry
import org.norviq.core.designsystem.component.FormErrorBanner
import org.norviq.core.designsystem.component.MetricTile
import org.norviq.core.designsystem.component.MetricValueStyle
import org.norviq.core.designsystem.component.NorviqButton
import org.norviq.core.designsystem.component.NorviqTextField
import org.norviq.core.designsystem.component.Overline
import org.norviq.core.designsystem.component.RangePicker
import org.norviq.core.designsystem.component.Section
import org.norviq.core.designsystem.component.StatusChip
import org.norviq.core.designsystem.component.Trend
import org.robolectric.annotation.Config

private const val JUST_FITS = "−124 580,42 US$"
private const val TOO_LONG = "−1 240 000,00 US$"

class ComponentTest : ComposeTest() {
    private var clicks = 0

    @Test
    fun textOutsideASurfaceIsReadableInTheDark() {
        var ink = Color.Unspecified
        show(Appearance.DARK) { ink = LocalContentColor.current }
        compose.runOnIdle { assertEquals(Color(0xFFE9E9E5), ink) }
    }

    @Test
    fun buttonRunsItsAction() {
        show { NorviqButton("Sign in", onClick = { clicks++ }) }
        compose.onNodeWithText("Sign in").assertCanBeTapped().performClick()
        assertEquals(1, clicks)
    }

    @Test
    fun buttonThatLoadsOrIsDisabledDoesNothing() {
        show {
            Column {
                NorviqButton("Saving", onClick = { clicks++ }, loading = true)
                NorviqButton("Off", onClick = { clicks++ }, enabled = false)
            }
        }
        compose.onNodeWithText("Saving").assertIsNotEnabled().assertStateIs("Loading…").performClick()
        compose.onNodeWithText("Off").assertIsNotEnabled().performClick()
        assertEquals(0, clicks)
    }

    @Test
    fun fieldSpeaksItsLabelAndItsOwnError() {
        var value by mutableStateOf("ana@")
        var error by mutableStateOf<String?>("Enter a valid email.")
        show { NorviqTextField(value, { value = it }, label = "Email", error = error) }
        val field = compose.onNodeWithText("Email")
        field.assertCanBeTapped().assert(spoken(SemanticsProperties.Error, "Enter a valid email."))

        field.performTextReplacement("ana@example.com")
        error = null
        field.assertTextContains("ana@example.com").assert(SemanticsMatcher.keyNotDefined(SemanticsProperties.Error))
    }

    @Test
    @Suppress("DEPRECATION") // As in NorviqTextField.
    fun maskedValueIsNeitherDrawnNorSpoken() {
        var password by mutableStateOf("hunter2!")
        show {
            NorviqTextField(
                password,
                {},
                label = "Password",
                modifier = Modifier.testTag("field"),
                visualTransformation = PasswordVisualTransformation()
            )
        }
        val field = compose.onNodeWithTag("field").fetchSemanticsNode()
        val forScreenReader = (field.root as View).accessibilityNodeProvider.createAccessibilityNodeInfo(field.id)
        assertEquals("••••••••", forScreenReader?.text.toString())
        assertTrue(forScreenReader!!.isPassword)
        assertFalse("hunter2!" in forScreenReader.toString())

        val drawn = pixelsOf("field")
        password = "Secret:)"
        assertArrayEquals(drawn, pixelsOf("field"))
    }

    @Test
    fun disabledFieldTakesNoInput() {
        show { NorviqTextField("ana@example.com", {}, label = "Email", enabled = false) }
        compose.onNodeWithText("Email").assertIsNotEnabled()
    }

    @Test
    fun fieldRunsItsKeyboardAction() {
        show {
            NorviqTextField(
                "ana@example.com",
                {},
                label = "Email",
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Go),
                keyboardActions = KeyboardActions(onGo = { clicks++ })
            )
        }
        compose.onNodeWithText("Email").performImeAction()
        assertEquals(1, clicks)
    }

    @Test
    fun iconButtonInAFieldIsItsOwn() {
        show {
            NorviqTextField("hunter2!", {}, label = "Password", trailingIcon = {
                IconButton({ clicks++ }) { Text("Show") }
            })
        }
        compose.onNodeWithText("Show").assertTouchHeightIsEqualTo(48.dp).performClick()
        assertEquals(1, clicks)
    }

    @Test
    fun chipSaysItsDirectionInTextAndInSpeech() {
        show {
            Column {
                StatusChip("3.2%", Trend.GAIN)
                StatusChip("1.1%", Trend.LOSS)
                StatusChip("0.0%", Trend.FLAT)
            }
        }
        compose.onNodeWithContentDescription("up 3.2%").assertTextEquals("▲ 3.2%")
        compose.onNodeWithContentDescription("down 1.1%").assertTextEquals("▼ 1.1%")
        compose.onNodeWithContentDescription("unchanged 0.0%").assertTextEquals("– 0.0%")
    }

    @Test
    fun errorRetryNamesTheProblemAndRetries() {
        show { ErrorRetry("The server did not answer.", onRetry = { clicks++ }) }
        compose.onNodeWithText("The server did not answer.")
            .assertTextContains("Something went wrong")
            .assert(spoken(SemanticsProperties.LiveRegion, LiveRegionMode.Polite))
        compose.onNodeWithText("Try again").assertCanBeTapped().performClick()
        assertEquals(1, clicks)
    }

    @Test
    @Config(qualifiers = "+pt-rPT")
    fun errorRetryInPortuguese() {
        show { ErrorRetry("O servidor não respondeu.", onRetry = {}) }
        compose.onNodeWithText("Algo correu mal", substring = true).assertExists()
        compose.onNodeWithText("Tentar novamente").assertExists()
    }

    @Test
    fun formErrorIsAnnounced() {
        show { FormErrorBanner("Wrong email or password.") }
        compose.onNodeWithText("Wrong email or password.")
            .assert(spoken(SemanticsProperties.LiveRegion, LiveRegionMode.Polite))
    }

    @Test
    fun overlineIsDrawnInCapitalsAndSpokenAsWritten() {
        show { Overline("Growth share") }
        compose.onNodeWithContentDescription("Growth share").assertTextEquals("GROWTH SHARE")
    }

    @Test
    fun sectionTitleIsAHeading() {
        show { Section("Recent activity") { Text("Rent") } }
        compose.onNodeWithText("Recent activity").assert(isHeading())
        compose.onNodeWithText("Rent").assertExists()
    }

    @Test
    fun tileIsSpokenAsOne() {
        show {
            Column {
                MetricTile("Cash", value = "€1,240.00", caption = "3 accounts")
                MetricTile("Yield", value = "—")
            }
        }
        compose.onNodeWithText("Cash").assertTextEquals("Cash", "€1,240.00", "3 accounts")
        compose.onNodeWithText("Yield").assert(spoken(SemanticsProperties.ContentDescription, listOf("Not available")))
    }

    /** Three in a row on a small phone, at the largest text. */
    @Test
    fun tileBreaksNoWordAndCutsNoNumber() {
        show(fontScale = 2f) {
            MetricTile("Avg / position", "48 432,05 US$", Modifier.width(104.dp), valueStyle = MetricValueStyle.COMPACT)
        }
        val label = layoutOf("Avg / position")
        val wordStart = "Avg / position".lastIndexOf(' ') + 1
        assertEquals(label.getLineForOffset(wordStart), label.getLineForOffset("Avg / position".lastIndex))
        val value = layoutOf("48 432,05 US$")
        assertEquals(1, value.lineCount)
        assertFalse(value.isLineEllipsized(0))
    }

    /** Tiles in a row take their height from the highest one, which is measured before its value shrinks. */
    @Test
    fun tileKeepsRoomForItsCaption() {
        show(fontScale = 2f) {
            Row(Modifier.height(IntrinsicSize.Min)) {
                MetricTile(
                    "Over budget",
                    "−€13,480.10",
                    Modifier.width(160.dp).fillMaxHeight(),
                    caption = "3 categories"
                )
            }
        }
        assertFalse(layoutOf("3 categories").didOverflowHeight)
    }

    /** One that fits to the pixel, and the one that the KDoc of the tile says does not. */
    @Test
    fun tileThatCannotShowItsValueStillSpeaksIt() {
        var fontScale by mutableFloatStateOf(1f)
        show({ Appearance.LIGHT to fontScale }) {
            // Anew, as on a phone, where another font scale restarts the activity.
            key(fontScale) {
                Column {
                    listOf(JUST_FITS, TOO_LONG).forEach {
                        MetricTile("Cash", it, Modifier.width(104.dp), valueStyle = MetricValueStyle.COMPACT)
                    }
                }
            }
        }
        listOf(1f, 1.3f, 2f).forEach {
            fontScale = it
            compose.waitForIdle()
            assertFalse("at $it", layoutOf(JUST_FITS).isLineEllipsized(0))
            assertTrue("at $it", layoutOf(TOO_LONG).isLineEllipsized(0))
        }
        compose.onNodeWithText(TOO_LONG).assertTextEquals("Cash", TOO_LONG)
    }

    @Test
    fun rangesAreIos() {
        assertEquals("1D 1W 1M 3M YTD 1Y 5Y ALL", titles(ChartRange.entries))
        assertEquals("1W 1M 3M 1Y ALL", titles(ChartRange.PORTFOLIO))
        assertEquals("1D 1W 1M 3M 1Y 5Y", titles(ChartRange.STOCK))
        assertEquals("1D 1W 1M 3M YTD 1Y ALL", titles(ChartRange.CRYPTO))
    }

    private fun titles(ranges: List<ChartRange>) = ranges.joinToString(" ") { it.title }

    @Test
    fun pickerSelectsARange() {
        var selected by mutableStateOf(ChartRange.ONE_MONTH)
        show { RangePicker(ChartRange.PORTFOLIO, selected, { selected = it }, label = "Chart range") }
        compose.onNodeWithContentDescription("Chart range").assertExists()
        compose.onNodeWithText("1M").assertIsSelected()
        compose.onNodeWithText("1Y").assertIsNotSelected().performClick().assertIsSelected()
        assertEquals(ChartRange.ONE_YEAR, selected)
        compose.onNodeWithText("1M").assertIsNotSelected()
    }

    @Test
    fun pickerIgnoresATapOnTheSelectedRange() {
        show { RangePicker(ChartRange.PORTFOLIO, ChartRange.ONE_MONTH, { clicks++ }, label = "Chart range") }
        compose.onNodeWithText("1M").performClick()
        assertEquals(0, clicks)
        compose.onNodeWithText("1Y").performClick()
        assertEquals(1, clicks)
    }

    @Test
    fun rangesThatFitAreOnOneLine() {
        show { RangePicker(ChartRange.STOCK, ChartRange.ALL, {}, "Chart range", Modifier.width(328.dp)) }
        ChartRange.STOCK.forEach { compose.onNodeWithText(it.title).assertCanBeTapped() }
        assertEquals(1, linesOf(ChartRange.STOCK))
    }

    /** Seven are too many for 48dp each on a small phone, and with large text even five are. */
    @Test
    fun rangesThatDoNotFitGoOnMoreLines() {
        show { RangePicker(ChartRange.CRYPTO, ChartRange.ALL, {}, "Chart range", Modifier.width(328.dp)) }
        ChartRange.CRYPTO.forEach { compose.onNodeWithText(it.title).assertCanBeTapped() }
        assertEquals(2, linesOf(ChartRange.CRYPTO))
    }

    private fun linesOf(ranges: List<ChartRange>) =
        ranges.map { compose.onNodeWithText(it.title).fetchSemanticsNode().boundsInRoot.top }.toSet().size

    private fun <T> spoken(key: SemanticsPropertyKey<T>, value: T) =
        SemanticsMatcher("${key.name} is $value") { it.config.getOrNull(key) == value }

    private fun SemanticsNodeInteraction.assertStateIs(value: String) =
        assert(spoken(SemanticsProperties.StateDescription, value))
}
