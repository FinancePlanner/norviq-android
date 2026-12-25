package org.norviq.core.designsystem.component

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import org.norviq.core.designsystem.R
import org.norviq.core.designsystem.theme.NorviqTheme

/** Why a form was refused, above its button. A screen reader says it as soon as it appears. */
@Composable
fun FormErrorBanner(message: String, modifier: Modifier = Modifier) {
    val colors = NorviqTheme.colors
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = NorviqTheme.shapes.control,
        color = colors.cardElevated,
        contentColor = colors.text,
        border = BorderStroke(1.dp, colors.loss)
    ) {
        Row(
            modifier = Modifier.padding(NorviqTheme.spacing.md),
            horizontalArrangement = Arrangement.spacedBy(NorviqTheme.spacing.sm)
        ) {
            Icon(painterResource(R.drawable.ds_ic_error), contentDescription = null, tint = colors.loss)
            Text(
                message,
                Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                style = NorviqTheme.typography.subhead
            )
        }
    }
}
