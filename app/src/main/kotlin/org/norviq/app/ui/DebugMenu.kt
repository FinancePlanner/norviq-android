package org.norviq.app.ui

import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.RadioButton
import androidx.compose.material3.SheetValue.Expanded
import androidx.compose.material3.SheetValue.Hidden
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import org.norviq.app.MainUiState
import org.norviq.app.R
import org.norviq.core.common.AppEnvironment
import org.norviq.core.common.AppLanguage
import org.norviq.core.common.Appearance
import org.norviq.core.designsystem.theme.NorviqTheme
import org.norviq.core.ui.R as Strings

/** For testers, in debug and beta builds. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun DebugMenu(
    state: MainUiState,
    actions: DebugActions,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier
) {
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        modifier = modifier,
        sheetState = rememberBottomSheetState(Hidden, enabledValues = setOf(Hidden, Expanded))
    ) {
        DebugMenuContent(state, actions)
    }
}

/** What is in the sheet. A sheet is a window of its own, which a screenshot test cannot take a picture of. */
@Composable
internal fun DebugMenuContent(state: MainUiState, actions: DebugActions, modifier: Modifier = Modifier) {
    val spacing = NorviqTheme.spacing
    val isEnabled = !state.isWorking
    Column(
        modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(bottom = spacing.lg),
        verticalArrangement = Arrangement.spacedBy(spacing.lg)
    ) {
        Text(
            stringResource(R.string.app_debug_menu),
            Modifier.padding(horizontal = spacing.xl).semantics { heading() },
            style = NorviqTheme.typography.title3
        )
        if (state.isWorking) LinearProgressIndicator(Modifier.fillMaxWidth())
        Picker(
            title = Strings.string.environment,
            options = actions.environments.associateWith { it.title },
            selected = state.environment,
            onSelect = actions.onEnvironment,
            isEnabled = isEnabled,
            note = R.string.app_environment_note
        )
        Picker(
            title = Strings.string.language,
            options = AppLanguage.entries.associateWith { it.title },
            selected = state.language,
            onSelect = actions.onLanguage,
            isEnabled = isEnabled
        )
        Picker(
            title = Strings.string.appearance,
            options = Appearance.entries.associateWith { it.title },
            selected = state.appearance,
            onSelect = actions.onAppearance,
            isEnabled = isEnabled
        )
        TextButton(actions.onSignOut, Modifier.padding(horizontal = spacing.md), enabled = isEnabled) {
            Text(stringResource(R.string.app_sign_out))
        }
    }
}

internal val AppEnvironment.title: Int
    get() = when (this) {
        AppEnvironment.LOCAL -> R.string.app_environment_local
        AppEnvironment.STAGING -> R.string.app_environment_staging
        AppEnvironment.PRODUCTION -> R.string.app_environment_production
    }

private val AppLanguage.title: Int
    get() = when (this) {
        AppLanguage.ENGLISH -> R.string.app_language_english
        AppLanguage.PORTUGUESE_PT -> R.string.app_language_portuguese
    }

private val Appearance.title: Int
    get() = when (this) {
        Appearance.SYSTEM -> Strings.string.system
        Appearance.LIGHT -> Strings.string.light
        Appearance.DARK -> Strings.string.dark
    }

@Composable
private fun <T> Picker(
    @StringRes title: Int,
    options: Map<T, Int>,
    selected: T,
    onSelect: (T) -> Unit,
    isEnabled: Boolean,
    @StringRes note: Int? = null
) {
    val spacing = NorviqTheme.spacing
    Column {
        Text(
            stringResource(title),
            Modifier.padding(horizontal = spacing.xl).semantics { heading() },
            color = NorviqTheme.colors.textSecondary,
            style = NorviqTheme.typography.subhead.copy(fontWeight = FontWeight.SemiBold)
        )
        if (note != null) {
            Text(
                stringResource(note),
                Modifier.padding(horizontal = spacing.xl),
                color = NorviqTheme.colors.textSecondary,
                style = NorviqTheme.typography.footnote
            )
        }
        Column(Modifier.selectableGroup()) {
            options.forEach { (option, text) ->
                Row(
                    Modifier
                        .fillMaxWidth()
                        .selectable(
                            selected = option == selected,
                            enabled = isEnabled,
                            role = Role.RadioButton,
                            onClick = { onSelect(option) }
                        )
                        .heightIn(min = 48.dp)
                        .padding(horizontal = spacing.xl, vertical = spacing.sm),
                    horizontalArrangement = Arrangement.spacedBy(spacing.md),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    RadioButton(selected = option == selected, onClick = null, enabled = isEnabled)
                    Text(stringResource(text), style = NorviqTheme.typography.body)
                }
            }
        }
    }
}
