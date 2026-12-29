package org.norviq.core.designsystem.component

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import org.norviq.core.designsystem.R
import org.norviq.core.designsystem.theme.NorviqTheme

/** What stands in for content that could not be loaded. [message] says why, in words for the user. */
@Composable
fun ErrorRetry(message: String, onRetry: () -> Unit, modifier: Modifier = Modifier) {
    val spacing = NorviqTheme.spacing
    Column(
        modifier = modifier.fillMaxWidth().padding(spacing.lg),
        verticalArrangement = Arrangement.spacedBy(spacing.md),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Column(
            modifier = Modifier.semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Polite },
            verticalArrangement = Arrangement.spacedBy(spacing.xs),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(
                stringResource(R.string.ds_something_went_wrong),
                style = NorviqTheme.typography.title3,
                textAlign = TextAlign.Center
            )
            Text(
                message,
                color = NorviqTheme.colors.textSecondary,
                style = NorviqTheme.typography.subhead,
                textAlign = TextAlign.Center
            )
        }
        OutlinedButton(
            onClick = onRetry,
            modifier = Modifier.heightIn(min = MinTouchTarget),
            shape = NorviqTheme.shapes.control,
            colors = ButtonDefaults.outlinedButtonColors(contentColor = NorviqTheme.colors.tint),
            border = BorderStroke(1.dp, NorviqTheme.colors.controlBorder)
        ) {
            Text(stringResource(R.string.ds_try_again))
        }
    }
}
