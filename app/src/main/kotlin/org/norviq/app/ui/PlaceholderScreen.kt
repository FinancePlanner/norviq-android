package org.norviq.app.ui

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import org.norviq.app.R
import org.norviq.core.designsystem.theme.NorviqTheme

/** Stands in for a screen that a later stage brings. */
@Composable
internal fun PlaceholderScreen(title: String, modifier: Modifier = Modifier, onBack: (() -> Unit)? = null) {
    ScreenFrame(title, modifier, onBack) {
        Text(
            stringResource(R.string.app_coming_later),
            Modifier.fillMaxWidth().padding(vertical = NorviqTheme.spacing.xxl),
            color = NorviqTheme.colors.textSecondary,
            style = NorviqTheme.typography.body,
            textAlign = TextAlign.Center
        )
    }
}
