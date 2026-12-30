package org.norviq.core.designsystem.component

import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import org.norviq.core.designsystem.R
import org.norviq.core.designsystem.theme.NorviqTheme

/** How much of its colour is behind a toast. */
private const val WASH = 0.14f

enum class ToastStyle(@DrawableRes internal val icon: Int, @StringRes internal val spoken: Int) {
    SUCCESS(R.drawable.ds_ic_check_circle, R.string.ds_toast_success),
    ERROR(R.drawable.ds_ic_warning, R.string.ds_toast_error),
    INFO(R.drawable.ds_ic_info, R.string.ds_toast_info)
}

/** A short message over a screen. A screen reader says it, and its kind, as soon as it appears. */
@Composable
fun ToastBanner(message: String, style: ToastStyle, modifier: Modifier = Modifier) {
    val colors = NorviqTheme.colors
    // Not the lighter gold of iOS for information: as small text it is hard to read on its own wash.
    val color = when (style) {
        ToastStyle.SUCCESS -> colors.gain
        ToastStyle.ERROR -> colors.loss
        ToastStyle.INFO -> colors.tint
    }
    val spoken = stringResource(style.spoken, message)
    Surface(
        modifier = modifier.fillMaxWidth().clearAndSetSemantics {
            contentDescription = spoken
            liveRegion = LiveRegionMode.Polite
        },
        shape = NorviqTheme.shapes.hero,
        // Solid: what is under a toast must not show through its text.
        color = color.copy(alpha = WASH).compositeOver(colors.card),
        contentColor = color
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(painterResource(style.icon), contentDescription = null, Modifier.size(18.dp))
            Text(message, style = NorviqTheme.typography.footnote.copy(fontWeight = FontWeight.SemiBold))
        }
    }
}
