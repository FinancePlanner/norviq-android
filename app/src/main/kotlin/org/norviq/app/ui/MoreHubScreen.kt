package org.norviq.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.onLongClick
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import org.norviq.app.R
import org.norviq.core.designsystem.theme.NorviqTheme
import org.norviq.core.navigation.AppDestination
import org.norviq.core.navigation.AppTab
import org.norviq.core.navigation.HubAccount
import org.norviq.core.navigation.HubAction
import org.norviq.core.navigation.HubSection
import org.norviq.core.ui.R as Strings

/**
 * The More tab: who is signed in, the sections, and the version of the app. [onOpenDebugMenu] is for a long press on
 * the version, and null in a release.
 */
@Composable
internal fun MoreHubScreen(
    account: HubAccount,
    sections: List<HubSection>,
    version: String,
    onAction: (HubAction) -> Unit,
    onOpenDebugMenu: (() -> Unit)?,
    modifier: Modifier = Modifier
) {
    ScreenFrame(stringResource(AppTab.MORE.title), modifier) {
        AccountRow(account) { onAction(HubAction.Push(AppDestination.SETTINGS)) }
        HubSections(sections, onAction)
        VersionLabel(version, onOpenDebugMenu, Modifier.align(Alignment.CenterHorizontally))
    }
}

/** Without the "Free" or "Pro" of iOS until the app knows which it is. */
@Composable
private fun AccountRow(account: HubAccount, onClick: () -> Unit) {
    val spacing = NorviqTheme.spacing
    HubCard {
        Row(
            Modifier
                .fillMaxWidth()
                .clickable(
                    onClickLabel = stringResource(R.string.app_open_settings),
                    role = Role.Button,
                    onClick = onClick
                )
                .padding(horizontal = spacing.lg, vertical = spacing.md),
            horizontalArrangement = Arrangement.spacedBy(spacing.md),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                Modifier
                    .sizeIn(minWidth = 44.dp, minHeight = 44.dp)
                    .background(NorviqTheme.colors.tintSoft, CircleShape)
                    .clearAndSetSemantics {},
                contentAlignment = Alignment.Center
            ) {
                Text(
                    account.initial,
                    color = NorviqTheme.colors.tint,
                    style = NorviqTheme.typography.body.copy(fontWeight = FontWeight.SemiBold)
                )
            }
            Text(
                account.name ?: stringResource(Strings.string.account),
                Modifier.weight(1f),
                style = NorviqTheme.typography.body.copy(fontWeight = FontWeight.SemiBold)
            )
            HubChevron()
        }
    }
}

@Composable
private fun VersionLabel(version: String, onLongPress: (() -> Unit)?, modifier: Modifier = Modifier) {
    Box(
        modifier.heightIn(min = 48.dp).then(if (onLongPress == null) Modifier else Modifier.longPress(onLongPress)),
        contentAlignment = Alignment.Center
    ) {
        Text(
            stringResource(R.string.app_version, version),
            Modifier.padding(horizontal = NorviqTheme.spacing.lg),
            color = NorviqTheme.colors.textTertiary,
            style = NorviqTheme.typography.footnote
        )
    }
}

/** No `combinedClickable`: a screen reader would then offer a tap that does nothing. */
@Composable
private fun Modifier.longPress(action: () -> Unit): Modifier {
    val currentAction by rememberUpdatedState(action)
    val label = stringResource(R.string.app_open_debug_menu)
    return pointerInput(Unit) { detectTapGestures(onLongPress = { currentAction() }) }
        .semantics(mergeDescendants = true) {
            onLongClick(label) {
                currentAction()
                true
            }
        }
}
