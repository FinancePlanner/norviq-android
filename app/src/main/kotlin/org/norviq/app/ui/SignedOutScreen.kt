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
import org.norviq.app.R
import org.norviq.core.designsystem.component.NorviqButton
import org.norviq.core.designsystem.theme.NorviqTheme

/** Stands in for the screen of stage 1. [signInTitle] is the text of a button that only a debug build has. */
@Composable
internal fun SignedOutScreen(
    modifier: Modifier = Modifier,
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
        if (signInTitle != null) NorviqButton(stringResource(signInTitle), onSignIn)
    }
}
