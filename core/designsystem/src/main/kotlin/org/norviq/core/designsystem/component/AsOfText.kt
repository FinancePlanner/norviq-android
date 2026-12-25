package org.norviq.core.designsystem.component

import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import java.time.LocalDate
import org.norviq.core.common.format.AsOf
import org.norviq.core.designsystem.R
import org.norviq.core.designsystem.theme.NorviqTheme
import org.norviq.core.designsystem.theme.currentAppLanguage

/**
 * "As of 11 Nov 2026", or "Prices as of 11 Nov 2026" as a warning once [AsOf.isStale]; the change next to it has to
 * go then. For a series from the API, [today] is [AsOf.utcDay].
 */
@Composable
fun AsOfText(date: LocalDate, today: LocalDate, modifier: Modifier = Modifier) {
    val label = AsOf.label(date, currentAppLanguage())
    val stale = AsOf.isStale(date, today)
    Text(
        stringResource(if (stale) R.string.ds_prices_as_of else R.string.ds_as_of, label),
        modifier,
        color = if (stale) NorviqTheme.colors.warning else NorviqTheme.colors.textSecondary,
        style = NorviqTheme.typography.caption
    )
}
