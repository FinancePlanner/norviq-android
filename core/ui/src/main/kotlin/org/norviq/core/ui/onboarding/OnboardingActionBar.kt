package org.norviq.core.ui.onboarding

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material3.HorizontalDivider
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import org.norviq.core.designsystem.theme.NorviqTheme

private const val DIVIDER_ALPHA = 0.3f

/** The strip at the foot of a step: the main action, and what [leading] puts before it. */
@Composable
fun OnboardingActionBar(
    primaryTitle: String,
    onPrimary: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    loading: Boolean = false,
    showsArrow: Boolean = false,
    leading: @Composable RowScope.() -> Unit = {}
) {
    FootStrip(modifier) {
        leading()
        OnboardingPrimaryButton(
            primaryTitle,
            onPrimary,
            Modifier.weight(1f),
            enabled = enabled,
            loading = loading,
            showsArrow = showsArrow
        )
    }
}

/** A faint line, then a row on the surface of the bars that keeps clear of the navigation bar of the phone. */
@Composable
internal fun FootStrip(modifier: Modifier = Modifier, content: @Composable RowScope.() -> Unit) {
    val colors = NorviqTheme.colors
    Column(modifier.fillMaxWidth().background(colors.topBar)) {
        HorizontalDivider(color = colors.separator.copy(alpha = colors.separator.alpha * DIVIDER_ALPHA))
        Row(
            Modifier
                .fillMaxWidth()
                .windowInsetsPadding(
                    WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal + WindowInsetsSides.Bottom)
                )
                .padding(horizontal = 20.dp, vertical = 14.dp),
            horizontalArrangement = Arrangement.spacedBy(NorviqTheme.spacing.md, Alignment.End),
            verticalAlignment = Alignment.CenterVertically,
            content = content
        )
    }
}
