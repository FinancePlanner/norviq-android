package org.norviq.core.designsystem.component

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit

private const val STEP = 0.02f

/**
 * The largest size, up to that of [style], at which each of [texts] fits into [width] on one line. If none does down to
 * the share [smallest] of it, that is the size.
 */
@Composable
fun sizeThatFits(
    texts: List<String>,
    style: TextStyle,
    width: Dp,
    smallest: Float,
    density: Density = LocalDensity.current
): TextUnit {
    val measurer = rememberTextMeasurer()
    return remember(measurer, texts, style, width, smallest, density) {
        with(density) {
            // In pixels, because Android enlarges a small text more than a large one.
            val sizes = generateSequence(1f) { it - STEP }.takeWhile { it > smallest } + smallest
            sizes.map { (it * style.fontSize.toPx()).toSp() }.let { candidates ->
                candidates.firstOrNull { size ->
                    texts.all {
                        measurer.measure(it, style.copy(fontSize = size), density = density).size.width <= width.toPx()
                    }
                } ?: candidates.last()
            }
        }
    }
}
