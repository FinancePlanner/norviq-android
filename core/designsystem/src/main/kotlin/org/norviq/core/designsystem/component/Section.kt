package org.norviq.core.designsystem.component

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import org.norviq.core.designsystem.theme.NorviqTheme

/** A titled part of a screen: a line on top and no surface, so it is not a card. */
@Composable
fun Section(
    title: String,
    modifier: Modifier = Modifier,
    action: @Composable () -> Unit = {},
    content: @Composable ColumnScope.() -> Unit
) {
    val spacing = NorviqTheme.spacing
    Column(modifier.fillMaxWidth()) {
        HorizontalDivider(color = NorviqTheme.colors.hairline)
        Row(
            modifier = Modifier.padding(top = spacing.xl, bottom = spacing.md),
            horizontalArrangement = Arrangement.spacedBy(spacing.lg),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                title,
                Modifier.weight(1f).semantics { heading() },
                style = NorviqTheme.typography.body.copy(fontWeight = FontWeight.SemiBold)
            )
            action()
        }
        content()
    }
}
