package org.norviq.core.designsystem

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertWidthIsAtLeast
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import org.junit.Rule
import org.junit.runner.RunWith
import org.norviq.core.common.Appearance
import org.norviq.core.designsystem.theme.NorviqTheme
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** A test of composables on a small phone, 360dp wide. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w360dp-h800dp-xhdpi")
// Gradle would run it as a test if it were not abstract.
@Suppress("AbstractClassCanBeConcreteClass")
abstract class ComposeTest {
    @get:Rule
    val compose = createComposeRule()

    protected fun show(
        appearance: Appearance = Appearance.LIGHT,
        fontScale: Float = 1f,
        content: @Composable () -> Unit
    ) = show({ appearance to fontScale }, content)

    /** With a theme and a font scale that can change while the content is shown. */
    protected fun show(variant: () -> Pair<Appearance, Float>, content: @Composable () -> Unit) {
        compose.setContent {
            val (appearance, fontScale) = variant()
            // As the setting does, on every Android version: small text doubles at 2.0, large text grows less.
            CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, fontScale)) {
                NorviqTheme(appearance, content)
            }
        }
    }

    protected fun pixelsOf(tag: String): IntArray {
        val image = compose.onNodeWithTag(tag).captureToImage().asAndroidBitmap()
        return IntArray(image.width * image.height).also {
            image.getPixels(it, 0, image.width, 0, 0, image.width, image.height)
        }
    }

    protected fun layoutOf(text: String): TextLayoutResult {
        val results = mutableListOf<TextLayoutResult>()
        compose.onNodeWithText(text, useUnmergedTree = true)
            .performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(results) }
        return results.single()
    }

    protected fun SemanticsNodeInteraction.assertCanBeTapped() =
        assertHeightIsAtLeast(48.dp).assertWidthIsAtLeast(48.dp)
}
