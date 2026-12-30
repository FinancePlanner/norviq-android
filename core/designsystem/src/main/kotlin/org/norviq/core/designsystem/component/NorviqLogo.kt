package org.norviq.core.designsystem.component

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import org.norviq.core.designsystem.R
import org.norviq.core.designsystem.theme.NorviqTheme

/** The artwork of the lockup, in pixels. */
private const val LOCKUP_SHAPE = 805f / 367f

/** The symbol. The theme of the app chooses the picture, which is not always the phone's. */
@Composable
fun NorviqLogo(modifier: Modifier = Modifier, size: Dp = 64.dp) {
    Image(
        painterResource(
            if (NorviqTheme.isDark) R.drawable.ds_norviq_icon_on_dark else R.drawable.ds_norviq_icon_on_light
        ),
        contentDescription = stringResource(R.string.ds_norviq),
        modifier = modifier.size(size)
    )
}

/** The symbol with the name. It gets narrower where there is no room for [width], and keeps its shape. */
@Composable
fun NorviqFullLogo(modifier: Modifier = Modifier, width: Dp = 220.dp) {
    Image(
        painterResource(
            if (NorviqTheme.isDark) R.drawable.ds_norviq_lockup_on_dark else R.drawable.ds_norviq_lockup_on_light
        ),
        contentDescription = stringResource(R.string.ds_norviq),
        modifier = modifier.width(width).aspectRatio(LOCKUP_SHAPE)
    )
}

/** Vig, the figure of the brand. A decoration, so a screen reader passes it by. */
@Composable
fun VigFull(modifier: Modifier = Modifier, height: Dp = 200.dp) {
    Image(painterResource(R.drawable.ds_vig_full), contentDescription = null, modifier = modifier.height(height))
}
