package org.norviq.app.ui

import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.res.stringResource
import org.norviq.app.BuildConfig
import org.norviq.app.MainUiState
import org.norviq.app.R
import org.norviq.core.ui.R as Strings

/**
 * The tabs, and the windows above them. Those have to close as soon as the session [isLeaving]: nothing else would keep
 * the next user from pressing what is in them. [debug] is null in a release.
 */
@Composable
internal fun SignedInScreen(
    state: MainUiState,
    isLeaving: Boolean,
    debug: DebugActions?,
    onDismissSignOutFailure: () -> Unit,
    shell: @Composable (onOpenDebugMenu: (() -> Unit)?) -> Unit = { TabShell(BuildConfig.VERSION_NAME, it) }
) {
    var isMenuOpen by rememberSaveable { mutableStateOf(false) }
    shell(if (debug == null) null else ({ isMenuOpen = true }))
    if (isLeaving) return
    if (debug != null && isMenuOpen) DebugMenu(state, debug, onDismiss = { isMenuOpen = false })
    if (state.signOutFailed) SignOutFailedDialog(onDismissSignOutFailure)
}

@Composable
private fun SignOutFailedDialog(onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        confirmButton = { TextButton(onDismiss) { Text(stringResource(Strings.string.ok)) } },
        title = { Text(stringResource(R.string.app_sign_out_failed_title)) },
        text = { Text(stringResource(R.string.app_sign_out_failed)) }
    )
}
