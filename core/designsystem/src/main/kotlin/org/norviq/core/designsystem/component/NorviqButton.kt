package org.norviq.core.designsystem.component

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import org.norviq.core.designsystem.R
import org.norviq.core.designsystem.theme.NorviqTheme

/** The primary action. While [loading] it keeps its look and its text, and cannot be pressed again. */
@Composable
fun NorviqButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    loading: Boolean = false
) {
    val colors = NorviqTheme.colors
    Button(
        onClick = onClick,
        modifier =
            modifier
                .fillMaxWidth()
                .heightIn(min = MinTouchTarget)
                .loadingState(loading),
        enabled = enabled && !loading,
        shape = NorviqTheme.shapes.card,
        colors =
            ButtonDefaults.buttonColors(
                disabledContainerColor = if (loading) colors.tint else colors.fillTertiary,
                disabledContentColor = if (loading) colors.onTint else colors.textDisabled
            ),
        contentPadding = PaddingValues(horizontal = NorviqTheme.spacing.lg, vertical = 15.dp)
    ) {
        if (loading) {
            ButtonSpinner(colors.onTint)
            Spacer(Modifier.width(NorviqTheme.spacing.sm))
        }
        Text(
            text,
            style = NorviqTheme.typography.body.copy(fontWeight = FontWeight.Bold),
            textAlign = TextAlign.Center
        )
    }
}

/** The ring in a button that waits. A screen reader is told by [loadingState] instead. */
@Composable
fun ButtonSpinner(color: Color, modifier: Modifier = Modifier) {
    CircularProgressIndicator(
        modifier = modifier.size(20.dp).clearAndSetSemantics {},
        color = color,
        strokeWidth = 2.dp,
        trackColor = color.copy(alpha = 0.3f)
    )
}

/** Has a screen reader say that a button is waiting. */
@Composable
fun Modifier.loadingState(loading: Boolean): Modifier {
    val waiting = stringResource(R.string.ds_loading)
    return semantics { if (loading) stateDescription = waiting }
}
