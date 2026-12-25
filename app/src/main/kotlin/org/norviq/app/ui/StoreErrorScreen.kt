package org.norviq.app.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import org.norviq.app.R
import org.norviq.core.designsystem.component.NorviqButton
import org.norviq.core.designsystem.theme.NorviqTheme

/**
 * The saved session cannot be opened this time. Trying again can help, and signing out nearly always does. Only when
 * that has failed too does it offer to clear the app's data.
 */
@Composable
internal fun StoreErrorScreen(
    isWorking: Boolean,
    signOutFailed: Boolean,
    onReadAgain: () -> Unit,
    onSignOut: () -> Unit,
    onClearAppData: () -> Unit,
    modifier: Modifier = Modifier
) {
    val spacing = NorviqTheme.spacing
    Column(
        modifier.fillMaxSize().safeDrawingPadding().verticalScroll(rememberScrollState()).padding(spacing.lg),
        verticalArrangement = Arrangement.spacedBy(spacing.md, Alignment.CenterVertically),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(
            stringResource(R.string.app_store_error_title),
            Modifier.semantics { heading() },
            style = NorviqTheme.typography.title3,
            textAlign = TextAlign.Center
        )
        Text(
            stringResource(if (signOutFailed) R.string.app_store_error_sign_out_failed else R.string.app_store_error),
            Modifier.semantics { liveRegion = LiveRegionMode.Polite },
            color = NorviqTheme.colors.textSecondary,
            style = NorviqTheme.typography.subhead,
            textAlign = TextAlign.Center
        )
        NorviqButton(stringResource(R.string.app_try_again), onReadAgain, loading = isWorking)
        TextButton(onSignOut, enabled = !isWorking) { Text(stringResource(R.string.app_sign_out)) }
        if (signOutFailed) {
            TextButton(onClearAppData, enabled = !isWorking) {
                Text(stringResource(R.string.app_clear_data), color = NorviqTheme.colors.loss)
            }
        }
    }
}
