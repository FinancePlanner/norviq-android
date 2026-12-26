package org.norviq.app.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import kotlinx.coroutines.delay
import org.norviq.app.R
import org.norviq.core.designsystem.component.NorviqButton
import org.norviq.core.designsystem.theme.NorviqTheme
import org.norviq.core.ui.R as Strings

/** Trying again and signing out both give up after 15 seconds. Two of them pass without a word, as on the splash. */
private const val SLOW_MILLIS = 2_000L

/**
 * The saved session cannot be opened this time. Trying again can help, and signing out nearly always does. Only when
 * that has failed too does it offer to clear the app's data. [isLeaving] says that something else takes its place.
 */
@Composable
internal fun StoreErrorScreen(
    isWorking: Boolean,
    signOutFailed: Boolean,
    clearFailed: Boolean,
    isLeaving: Boolean,
    onReadAgain: () -> Unit,
    onSignOut: () -> Unit,
    onClearAppData: () -> Unit,
    modifier: Modifier = Modifier
) {
    val spacing = NorviqTheme.spacing
    // Every process begins without a failed sign-out, but can be given the question of the last one.
    var asksToClear by rememberSaveable { mutableStateOf(false) }
    if (!signOutFailed && asksToClear) {
        SideEffect { asksToClear = false }
    }
    val isSlow by produceState(false, isWorking) {
        value = false
        if (isWorking) {
            delay(SLOW_MILLIS)
            value = true
        }
    }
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
            TextButton({ asksToClear = true }, enabled = !isWorking) {
                Text(stringResource(R.string.app_clear_data), color = NorviqTheme.colors.loss)
            }
        }
        if (isSlow) {
            Notice(stringResource(R.string.app_splash_slow))
        } else if (clearFailed) {
            Notice(stringResource(R.string.app_clear_data_failed))
        }
    }
    if (asksToClear && signOutFailed && !isLeaving) {
        ClearDataDialog(
            onConfirm = {
                asksToClear = false
                onClearAppData()
            },
            onDismiss = { asksToClear = false }
        )
    }
}

@Composable
private fun Notice(text: String) {
    Text(
        text,
        Modifier.semantics { liveRegion = LiveRegionMode.Polite },
        color = NorviqTheme.colors.textSecondary,
        style = NorviqTheme.typography.subhead,
        textAlign = TextAlign.Center
    )
}

@Composable
private fun ClearDataDialog(onConfirm: () -> Unit, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        confirmButton = {
            TextButton(onConfirm) {
                Text(stringResource(R.string.app_clear_data_confirm), color = NorviqTheme.colors.loss)
            }
        },
        dismissButton = { TextButton(onDismiss) { Text(stringResource(Strings.string.cancel)) } },
        title = { Text(stringResource(R.string.app_clear_data_title)) },
        text = { Text(stringResource(R.string.app_clear_data_explanation)) }
    )
}
