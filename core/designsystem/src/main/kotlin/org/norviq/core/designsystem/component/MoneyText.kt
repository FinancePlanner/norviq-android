package org.norviq.core.designsystem.component

import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import org.norviq.core.common.format.MoneyFormatter
import org.norviq.core.designsystem.R
import org.norviq.core.designsystem.theme.NorviqTheme
import org.norviq.core.designsystem.theme.currentAppLanguage

/**
 * An amount in the currency the data gave. No amount is "—", and no currency is the number and "—", never "$".
 * With [signed], for a change, it has a plus as well as a minus.
 */
@Composable
fun MoneyText(
    value: Double?,
    currencyCode: String?,
    modifier: Modifier = Modifier,
    signed: Boolean = false,
    color: Color = LocalContentColor.current,
    style: TextStyle = NorviqTheme.typography.numeric
) {
    val language = currentAppLanguage()
    val shown =
        if (signed) {
            MoneyFormatter.signed(value, currencyCode, language)
        } else {
            MoneyFormatter.format(value, currencyCode, language)
        }
    Text(shown, modifier.speakIfUnavailable(shown), color = color, style = style)
}

/** Says "Not available" for a lone dash, which a screen reader would skip. */
@Composable
internal fun Modifier.speakIfUnavailable(shown: String): Modifier {
    if (shown != MoneyFormatter.UNAVAILABLE) return this
    val spoken = stringResource(R.string.ds_not_available)
    return semantics { contentDescription = spoken }
}
