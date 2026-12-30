package org.norviq.core.designsystem.component

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import org.norviq.core.designsystem.theme.NorviqTheme

/** A solid card with a hairline around it. [elevated] is for a card on another card. */
@Composable
fun NorviqCard(
    modifier: Modifier = Modifier,
    elevated: Boolean = false,
    shape: Shape = NorviqTheme.shapes.card,
    padding: Dp = NorviqTheme.spacing.lg,
    content: @Composable ColumnScope.() -> Unit
) {
    val colors = NorviqTheme.colors
    Surface(
        modifier = modifier,
        shape = shape,
        color = if (elevated) colors.cardElevated else colors.card,
        contentColor = colors.text,
        border = BorderStroke(1.dp, colors.hairline)
    ) {
        Column(Modifier.padding(padding), content = content)
    }
}
