package org.norviq.app.ui

import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import org.norviq.app.R
import org.norviq.core.common.AppEnvironment
import org.norviq.core.designsystem.component.NorviqButton
import org.norviq.core.designsystem.theme.NorviqTheme

/**
 * Stands in for the screen of stage 1. [environment] is for testers and null in a release. [signInTitle] is the text of
 * a button that only a debug build has.
 */
@Composable
internal fun SignedOutScreen(
    // For what stage 1 shows here in a window of its own, such as a sheet.
    @Suppress("UnusedParameter") isLeaving: Boolean,
    modifier: Modifier = Modifier,
    environment: AppEnvironment? = null,
    environmentFailed: Boolean = false,
    @StringRes signInTitle: Int? = null,
    onSignIn: () -> Unit = {}
) {
    val spacing = NorviqTheme.spacing
    Column(
        modifier.fillMaxSize().safeDrawingPadding().verticalScroll(rememberScrollState()).padding(spacing.lg),
        verticalArrangement = Arrangement.spacedBy(spacing.lg, Alignment.CenterVertically),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(stringResource(R.string.app_signed_out), style = NorviqTheme.typography.title3)
        if (environment != null) {
            if (environmentFailed) {
                Text(
                    stringResource(R.string.app_environment_failed),
                    Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                    textAlign = TextAlign.Center,
                    style = NorviqTheme.typography.body
                )
            }
            Text(
                stringResource(R.string.app_environment, stringResource(environment.title)),
                color = NorviqTheme.colors.textSecondary,
                textAlign = TextAlign.Center,
                style = NorviqTheme.typography.subhead
            )
        }
        if (signInTitle != null) NorviqButton(stringResource(signInTitle), onSignIn)
    }
}
