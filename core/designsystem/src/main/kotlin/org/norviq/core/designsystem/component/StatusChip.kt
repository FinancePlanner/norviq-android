package org.norviq.core.designsystem.component

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import org.norviq.core.designsystem.theme.NorviqTheme

/** A small label for a change: [text] is "3.2%", and the chip adds the direction, drawn ("▲") and spoken ("up"). */
@Composable
fun StatusChip(text: String, trend: Trend, modifier: Modifier = Modifier) {
    val spoken = trend.spoken(text)
    Surface(
        modifier = modifier,
        shape = CircleShape,
        color = NorviqTheme.colors.cardElevated,
        contentColor = trend.color,
        border = BorderStroke(1.dp, NorviqTheme.colors.hairline)
    ) {
        Text(
            "${trend.glyph} $text",
            Modifier
                .padding(horizontal = NorviqTheme.spacing.sm, vertical = NorviqTheme.spacing.xs)
                .semantics { contentDescription = spoken },
            style = NorviqTheme.typography.footnote.copy(fontWeight = FontWeight.SemiBold)
        )
    }
}
