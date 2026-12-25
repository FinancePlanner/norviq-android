package org.norviq.core.designsystem.component

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.foundation.text.modifiers.TextAutoSizeLayoutScope
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import kotlin.math.floor
import org.norviq.core.designsystem.theme.NorviqTheme

/** How far text shrinks to fit a tile, as a part of its size before the user's font scale. */
private const val SMALLEST = 0.6f

/** What the value means. It colours the value only, so the value needs a sign or an arrow of its own as well. */
enum class MetricTone { NEUTRAL, GAIN, LOSS, WARNING }

/** [COMPACT] is for three or more tiles in a row. */
enum class MetricValueStyle { REGULAR, COMPACT }

/**
 * A figure with its label. [value] and [caption] come formatted.
 *
 * A [value] that is too long shrinks, to 0.6 of its size as on iOS, and then ends in "…". Three [MetricValueStyle.COMPACT]
 * tiles in a row on a 360dp phone have room for "−124 580,42 US$" at any font scale, but not for "−1 240 000,00 US$";
 * put such amounts in fewer tiles. A screen reader gets all of it either way.
 */
@Composable
fun MetricTile(
    label: String,
    value: String,
    modifier: Modifier = Modifier,
    caption: String? = null,
    tone: MetricTone = MetricTone.NEUTRAL,
    valueStyle: MetricValueStyle = MetricValueStyle.REGULAR
) {
    val colors = NorviqTheme.colors
    val typography = NorviqTheme.typography
    Surface(
        modifier = modifier.fillMaxWidth().semantics(mergeDescendants = true) {},
        shape = NorviqTheme.shapes.control,
        color = colors.cardElevated,
        contentColor = colors.text
    ) {
        Column(
            modifier = Modifier.padding(NorviqTheme.spacing.md),
            verticalArrangement = Arrangement.spacedBy(NorviqTheme.spacing.xs)
        ) {
            Text(
                label,
                color = colors.textSecondary,
                autoSize = WholeWords(smallest = typography.subhead.smallest(), largest = typography.subhead.fontSize),
                style = typography.subhead.withShrinkingLines()
            )
            MetricValue(
                value = value,
                tone = tone,
                style =
                    when (valueStyle) {
                        MetricValueStyle.REGULAR -> typography.metricNumber
                        MetricValueStyle.COMPACT -> typography.numeric
                    }
            )
            if (caption != null) Text(caption, color = colors.textTertiary, style = typography.caption)
        }
    }
}

/** On one line, because half a number is a wrong number. */
@Composable
private fun MetricValue(value: String, tone: MetricTone, style: TextStyle) {
    val colors = NorviqTheme.colors
    Text(
        value,
        Modifier.speakIfUnavailable(value),
        color =
            when (tone) {
                MetricTone.NEUTRAL -> colors.text
                MetricTone.GAIN -> colors.gain
                MetricTone.LOSS -> colors.loss
                MetricTone.WARNING -> colors.warning
            },
        autoSize = TextAutoSize.StepBased(minFontSize = style.smallest(), maxFontSize = style.fontSize),
        overflow = TextOverflow.Ellipsis,
        maxLines = 1,
        style = style.withShrinkingLines()
    )
}

/** A line height in proportion to the text. In sp it would stay, and push the caption out of the tile. */
private fun TextStyle.withShrinkingLines() = copy(lineHeight = (lineHeight.value / fontSize.value).em)

@Composable
@ReadOnlyComposable
private fun TextStyle.smallest(): TextUnit = with(LocalDensity.current) { (fontSize.value * SMALLEST).dp.toSp() }

/** The largest size at which the longest word fits on a line. Android would break the word, "Positi" and "ons". */
private data class WholeWords(private val smallest: TextUnit, private val largest: TextUnit) : TextAutoSize {
    override fun TextAutoSizeLayoutScope.getFontSize(constraints: Constraints, text: AnnotatedString): TextUnit {
        val needed = performLayout(constraints, text, largest).multiParagraph.intrinsics.minIntrinsicWidth
        val available = constraints.maxWidth.toFloat()
        if (needed <= available) return largest
        // Font sizes grow less than in proportion to the font scale, so not in sp.
        val fitting = largest.toPx() * available / needed
        return maxOf(smallest.toPx(), floor(fitting)).toSp()
    }
}
