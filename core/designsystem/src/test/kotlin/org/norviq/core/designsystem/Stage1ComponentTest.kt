package org.norviq.core.designsystem

import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.PressInteraction
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.isHeading
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.norviq.core.common.Appearance
import org.norviq.core.designsystem.component.NorviqFullLogo
import org.norviq.core.designsystem.component.PageHeader
import org.norviq.core.designsystem.component.ToastBanner
import org.norviq.core.designsystem.component.ToastStyle
import org.norviq.core.designsystem.component.pressable

class Stage1ComponentTest : ComposeTest() {
    @Test
    fun thePageHeaderIsOneHeading() {
        show { PageHeader("Wealth", "Holdings", subtitle = "Your positions", trailing = { Text("Edit") }) }

        compose.onNodeWithText("Holdings").assert(isHeading())
        compose.onNodeWithText("Your positions").assert(isHeading())
        compose.onNodeWithText("Edit").assert(SemanticsMatcher.keyNotDefined(SemanticsProperties.Heading))
    }

    @Test
    fun aToastSaysWhatKindItIsAsSoonAsItAppears() {
        show {
            Column {
                ToastBanner("Sent.", ToastStyle.SUCCESS)
                ToastBanner("Not sent.", ToastStyle.ERROR)
                ToastBanner("Sent again.", ToastStyle.INFO)
            }
        }

        listOf("Success. Sent.", "Error. Not sent.", "Info. Sent again.").forEach {
            compose.onNodeWithContentDescription(it)
                .assert(SemanticsMatcher.expectValue(SemanticsProperties.LiveRegion, LiveRegionMode.Polite))
        }
    }

    @Test
    fun theLogoHasTheShapeOfItsArtworkAndTheNameOfTheApp() {
        show { NorviqFullLogo(width = 161.dp) }

        val bounds = compose.onNodeWithContentDescription("Norviq").getBoundsInRoot()

        assertEquals(161f, (bounds.right - bounds.left).value, 0.5f)
        assertEquals(161f * 367 / 805, (bounds.bottom - bounds.top).value, 0.5f)
    }

    @Test
    fun whatIsPressedGivesWayAndComesBack() {
        val source = MutableInteractionSource()
        show(Appearance.LIGHT) {
            Box(Modifier.testTag("card").pressable(source).clickable {}.size(100.dp)) { Text("Card") }
        }
        val press = PressInteraction.Press(Offset.Zero)
        val widthOf = { compose.onNodeWithTag("card").getBoundsInRoot().run { right - left }.value }
        val atRest = widthOf()

        compose.runOnIdle { runBlocking { source.emit(press) } }
        val pressed = widthOf()
        compose.runOnIdle { runBlocking { source.emit(PressInteraction.Release(press)) } }

        assertTrue("$pressed", pressed < atRest)
        assertEquals(atRest, widthOf(), 0.5f)
    }

    @Test
    fun aCancelledPressComesBackToo() {
        val source = MutableInteractionSource()
        // The clickable makes the bounds those of what is inside the layer. Without it they never change.
        show { Box(Modifier.testTag("card").pressable(source).clickable {}.size(100.dp)) }
        val press = PressInteraction.Press(Offset.Zero)
        val widthOf = { compose.onNodeWithTag("card").getBoundsInRoot().run { right - left }.value }

        compose.runOnIdle { runBlocking { source.emit(press) } }
        compose.runOnIdle { runBlocking { source.emit(PressInteraction.Cancel(press)) } }

        assertEquals(100f, widthOf(), 0.5f)
    }

    @Test
    fun aPressIsForgottenWithTheSourceThatToldOfIt() {
        val first = MutableInteractionSource()
        var source by mutableStateOf(first)
        show { Box(Modifier.testTag("card").pressable(source).clickable {}.size(100.dp)) }

        compose.runOnIdle { runBlocking { first.emit(PressInteraction.Press(Offset.Zero)) } }
        compose.runOnIdle { source = MutableInteractionSource() }

        assertEquals(100f, cardWidth(), 0.5f)
    }

    @Test
    fun aReleaseWithoutItsPressDoesNotSwallowTheNextOne() {
        val source = MutableInteractionSource()
        show { Box(Modifier.testTag("card").pressable(source).clickable {}.size(100.dp)) }

        compose.runOnIdle {
            runBlocking { source.emit(PressInteraction.Release(PressInteraction.Press(Offset.Zero))) }
        }
        compose.runOnIdle { runBlocking { source.emit(PressInteraction.Press(Offset.Zero)) } }

        assertTrue("${cardWidth()}", cardWidth() < 99f)
    }

    @Test
    fun whatIsSwitchedOffUnderAFingerComesBack() {
        val source = MutableInteractionSource()
        var enabled by mutableStateOf(true)
        show {
            Box(
                Modifier
                    .testTag("card")
                    .pressable(source)
                    .clickable(source, indication = null, enabled = enabled) {}
                    .size(100.dp)
            )
        }

        compose.onNodeWithTag("card").performTouchInput { down(center) }
        compose.mainClock.advanceTimeBy(500)
        assertTrue("${cardWidth()}", cardWidth() < 99f)
        compose.runOnIdle { enabled = false }

        assertEquals(100f, cardWidth(), 0.5f)
    }

    private fun cardWidth() = compose.onNodeWithTag("card").getBoundsInRoot().run { right - left }.value
}
