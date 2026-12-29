package org.norviq.core.designsystem.component

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import org.norviq.core.designsystem.theme.NorviqTheme

/** Picks the range of a chart. [label] names the picker to a screen reader; [onSelect] gets only a new range. */
@Composable
fun RangePicker(
    ranges: List<ChartRange>,
    selected: ChartRange,
    onSelect: (ChartRange) -> Unit,
    label: String,
    modifier: Modifier = Modifier
) {
    EqualColumns(
        modifier
            .clip(NorviqTheme.shapes.control)
            .background(NorviqTheme.colors.fillTertiary)
            .selectableGroup()
            .semantics { contentDescription = label }
    ) {
        ranges.forEach { range ->
            val isSelected = range == selected
            Segment(range, isSelected, onClick = { if (!isSelected) onSelect(range) })
        }
    }
}

@Composable
private fun Segment(range: ChartRange, selected: Boolean, onClick: () -> Unit) {
    val colors = NorviqTheme.colors
    Box(
        Modifier
            .clip(NorviqTheme.shapes.control)
            .selectable(selected, role = Role.RadioButton, onClick = onClick)
            .defaultMinSize(MinTouchTarget, MinTouchTarget)
            // Inside the touch target, so the track shows around the selected one.
            .padding(3.dp)
            .background(if (selected) colors.tint else colors.tint.copy(alpha = 0f), NorviqTheme.shapes.small),
        contentAlignment = Alignment.Center
    ) {
        Text(
            range.title,
            Modifier.padding(horizontal = NorviqTheme.spacing.xs),
            color = if (selected) colors.onTint else colors.textSecondary,
            softWrap = false,
            style = NorviqTheme.typography.footnote.copy(fontWeight = FontWeight.SemiBold)
        )
    }
}

/** Children of equal width on one line, or on as many as it takes to give each the width of the widest. */
@Composable
private fun EqualColumns(modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    Layout(content, modifier) { children, constraints ->
        val widest = children.maxOfOrNull { it.maxIntrinsicWidth(Constraints.Infinity) } ?: 0
        val width = if (constraints.hasBoundedWidth) constraints.maxWidth else widest * children.size
        val fit = if (widest == 0) 1 else (width / widest).coerceIn(1, children.size)
        val rows = (children.size + fit - 1) / fit
        val columns = (children.size + rows - 1) / rows.coerceAtLeast(1)
        val columnWidth = if (columns == 0) 0 else width / columns
        val rowHeight = children.maxOfOrNull { it.maxIntrinsicHeight(columnWidth) } ?: 0
        val cells = children.map { it.measure(Constraints.fixed(columnWidth, rowHeight)) }
        layout(width, rowHeight * rows) {
            cells.forEachIndexed { index, cell ->
                cell.placeRelative(x = index % columns * columnWidth, y = index / columns * rowHeight)
            }
        }
    }
}
