package org.norviq.core.designsystem

import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.PressInteraction
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.ui.Modifier
import androidx.compose.ui.MotionDurationScale
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.norviq.core.designsystem.component.pressable
import org.robolectric.RobolectricTestRunner

/** A phone with animations switched off. */
@RunWith(RobolectricTestRunner::class)
class PressableStillTest {
    @get:Rule
    val compose = createComposeRule(
        effectContext = object : MotionDurationScale {
            override val scaleFactor = 0f
        }
    )

    @Test
    fun whatIsPressedKeepsItsSize() {
        val source = MutableInteractionSource()
        compose.setContent { Box(Modifier.testTag("card").pressable(source).clickable {}.size(100.dp)) }

        compose.runOnIdle { runBlocking { source.emit(PressInteraction.Press(Offset.Zero)) } }

        val bounds = compose.onNodeWithTag("card").getBoundsInRoot()
        assertEquals(100f, (bounds.right - bounds.left).value, 0.5f)
    }
}
