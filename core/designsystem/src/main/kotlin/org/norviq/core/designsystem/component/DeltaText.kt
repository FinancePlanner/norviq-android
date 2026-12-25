package org.norviq.core.designsystem.component

import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import org.norviq.core.common.format.MoneyFormatter
import org.norviq.core.designsystem.theme.NorviqTheme
import org.norviq.core.designsystem.theme.currentAppLanguage

/** "12 months" fits; "vs previous close" does not and may wrap. */
private const val SHORT_BASIS = 12
private const val NBSP = '\u00A0'

/**
 * A change: "▲ +3.2% · +€120.00 1 year". [basis] says since when or against what; a change without it means
 * nothing, so pass "" only where there is none.
 *
 * Draws nothing without a [fraction]: a change that is not known is hidden, not zero.
 */
@Composable
fun DeltaText(
    fraction: Double?,
    basis: String,
    modifier: Modifier = Modifier,
    amount: Double? = null,
    currencyCode: String? = null,
    style: TextStyle = NorviqTheme.typography.numeric
) {
    val language = currentAppLanguage()
    val percent = MoneyFormatter.percent(fraction, language) ?: return
    val trend =
        when (percent.sign) {
            1 -> Trend.GAIN
            -1 -> Trend.LOSS
            else -> Trend.FLAT
        }
    val money = amount?.takeIf(Double::isFinite)?.let { MoneyFormatter.signed(it, currencyCode, language) }
    val spoken = trend.spoken(percent.unsigned) + money?.let { ", $it" }.orEmpty() + since(basis)
    // Else a line could end in "+€120.00 1", with "year" on the next.
    val unbroken = if (basis.length <= SHORT_BASIS) basis.replace(' ', NBSP) else basis
    val shown = trend.glyph + " " + percent.signed + money?.let { " · $it" }.orEmpty() + since(unbroken)
    Text(shown, modifier.semantics { contentDescription = spoken }, color = trend.color, style = style)
}

private fun since(basis: String) = if (basis.isEmpty()) "" else " $basis"
