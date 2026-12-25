package org.norviq.app.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import org.norviq.app.R
import org.norviq.core.designsystem.component.Overline
import org.norviq.core.designsystem.theme.NorviqTheme
import org.norviq.core.ui.R as Strings

private const val FADE_IN_MILLIS = 320
private const val IS_DARK = 0.5f

/** The lockup and the tagline on the colour of the window, as on iOS. [isSlow] says that this takes too long. */
@Composable
internal fun SplashScreen(isSlow: Boolean, modifier: Modifier = Modifier) {
    val spacing = NorviqTheme.spacing
    val shown = remember { Animatable(0f) }
    LaunchedEffect(Unit) { shown.animateTo(1f, tween(FADE_IN_MILLIS)) }
    Box(
        modifier.fillMaxSize().safeDrawingPadding().padding(spacing.lg).graphicsLayer { alpha = shown.value }
    ) {
        Column(
            Modifier.align(Alignment.Center),
            verticalArrangement = Arrangement.spacedBy(spacing.lg),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            // The app's own theme decides, which is not always the phone's.
            val onDark = NorviqTheme.colors.page.luminance() < IS_DARK
            Image(
                painterResource(if (onDark) R.drawable.app_lockup_on_dark else R.drawable.app_lockup_on_light),
                contentDescription = stringResource(R.string.app_name),
                modifier = Modifier.widthIn(max = 236.dp)
            )
            Overline(stringResource(Strings.string.discipline_creates_freedom))
        }
        Column(
            Modifier.align(Alignment.BottomCenter).fillMaxWidth().padding(bottom = spacing.xl),
            verticalArrangement = Arrangement.spacedBy(spacing.md),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            CircularProgressIndicator(
                Modifier.size(22.dp).clearAndSetSemantics {},
                color = NorviqTheme.colors.tint,
                strokeWidth = 2.dp
            )
            Text(
                stringResource(if (isSlow) R.string.app_splash_slow else Strings.string.loading_your_workspace),
                Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                color = NorviqTheme.colors.textSecondary,
                style = NorviqTheme.typography.caption,
                textAlign = TextAlign.Center
            )
        }
    }
}
