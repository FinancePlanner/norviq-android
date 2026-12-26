package org.norviq.app.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.Hyphens
import androidx.compose.ui.unit.dp
import org.norviq.app.R
import org.norviq.core.designsystem.theme.NorviqTheme
import org.norviq.core.navigation.HubAction
import org.norviq.core.navigation.HubRow
import org.norviq.core.navigation.HubSection
import org.norviq.core.navigation.HubTap
import org.norviq.core.ui.R as Strings

/** Above this the marks of a row go below its title and the arrow goes, or a long word would not fit beside them. */
private const val LARGE_TEXT = 1.3f

/** The sections of a hub, each a card with a title above it. */
@Composable
internal fun HubSections(sections: List<HubSection>, onAction: (HubAction) -> Unit, modifier: Modifier = Modifier) {
    val spacing = NorviqTheme.spacing
    Column(modifier, verticalArrangement = Arrangement.spacedBy(spacing.xl)) {
        sections.forEach { section ->
            Column(verticalArrangement = Arrangement.spacedBy(spacing.sm)) {
                Text(
                    stringResource(section.title),
                    Modifier.padding(horizontal = spacing.xs).semantics { heading() },
                    color = NorviqTheme.colors.textSecondary,
                    style = NorviqTheme.typography.subhead.copy(fontWeight = FontWeight.SemiBold)
                )
                HubCard {
                    section.rows.forEachIndexed { index, row ->
                        if (index > 0) HorizontalDivider(color = NorviqTheme.colors.hairline)
                        // Nobody knows yet who has Pro, and there is no paywall. The row opens its placeholder.
                        HubRowButton(row) { onAction((row.tap(userIsPro = true) as HubTap.Perform).action) }
                    }
                }
            }
        }
    }
}

/** The surface of `NorviqCard`, but its rows reach the edges, so that a press does. */
@Composable
internal fun HubCard(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = NorviqTheme.shapes.card,
        color = NorviqTheme.colors.card,
        border = BorderStroke(1.dp, NorviqTheme.colors.hairline)
    ) {
        Column(content = content)
    }
}

@Composable
private fun HubRowButton(row: HubRow, onClick: () -> Unit) {
    val spacing = NorviqTheme.spacing
    val isLarge = LocalDensity.current.fontScale > LARGE_TEXT
    val marks = @Composable {
        if (row.newCount > 0) {
            Text(
                pluralStringResource(Strings.plurals.arg_new, row.newCount, row.newCount),
                color = NorviqTheme.colors.textSecondary,
                style = NorviqTheme.typography.subhead
            )
        }
        if (row.isPro) ProBadge()
    }
    Row(
        Modifier
            .fillMaxWidth()
            .clickable(role = Role.Button, onClick = onClick)
            .heightIn(min = 56.dp)
            .padding(horizontal = spacing.lg, vertical = spacing.md),
        horizontalArrangement = Arrangement.spacedBy(spacing.md),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(painterResource(row.icon.drawable), contentDescription = null, tint = NorviqTheme.colors.textSecondary)
        Column(
            Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(spacing.xs)
        ) {
            Text(stringResource(row.title), style = NorviqTheme.typography.body.copy(hyphens = Hyphens.Auto))
            if (isLarge) marks()
        }
        if (!isLarge) {
            marks()
            HubChevron()
        }
    }
}

@Composable
private fun ProBadge() {
    Surface(shape = CircleShape, color = NorviqTheme.colors.tintSoft, contentColor = NorviqTheme.colors.tint) {
        Text(
            stringResource(Strings.string.pro),
            Modifier.padding(horizontal = NorviqTheme.spacing.sm, vertical = 2.dp),
            style = NorviqTheme.typography.caption.copy(fontWeight = FontWeight.SemiBold)
        )
    }
}

@Composable
internal fun HubChevron(modifier: Modifier = Modifier) {
    Icon(
        painterResource(R.drawable.app_ic_chevron_right),
        contentDescription = null,
        modifier = modifier,
        tint = NorviqTheme.colors.textTertiary
    )
}
