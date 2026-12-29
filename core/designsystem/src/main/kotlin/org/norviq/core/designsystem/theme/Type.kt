package org.norviq.core.designsystem.theme

import androidx.compose.material3.Typography
import androidx.compose.runtime.Immutable
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.unit.sp
import org.norviq.core.designsystem.R

/** A step of the type scale, in sp. */
internal class TokenType(val size: Int, val lineHeight: Int)

/** Material's body size, which people's system font scale is tuned to. The token is iOS's 17. */
private const val BODY_SIZE = 16

/** Figures of equal width, so that numbers line up and do not jump when they change. */
private const val TABULAR_FIGURES = "tnum"

private val Brygada = FontFamily(Font(R.font.brygada1918_semibold, FontWeight.SemiBold))

@Immutable
data class NorviqTypography(
    val display: TextStyle = TypeTokens.display.style(FontWeight.SemiBold),
    val title1: TextStyle = TypeTokens.title1.style(FontWeight.Bold),
    val title2: TextStyle = TypeTokens.title2.style(FontWeight.Bold),
    val title3: TextStyle = TypeTokens.title3.style(FontWeight.SemiBold),
    val body: TextStyle = TypeTokens.body.style().copy(fontSize = BODY_SIZE.sp),
    val subhead: TextStyle = TypeTokens.subhead.style(),
    val footnote: TextStyle = TypeTokens.footnote.style(),
    val caption: TextStyle = TypeTokens.caption.style(),
    val caption2: TextStyle = TypeTokens.caption2.style(),
    /** Page titles and the greeting on Today, in Brygada 1918. Never a figure, a ticker or a control. */
    val pageTitle: TextStyle = TypeTokens.title1.style(FontWeight.SemiBold).copy(fontFamily = Brygada),
    /** The one large figure of a screen. */
    val displayNumber: TextStyle = display.copy(fontFeatureSettings = TABULAR_FIGURES),
    val metricNumber: TextStyle =
        title2.copy(fontWeight = FontWeight.SemiBold, fontFeatureSettings = TABULAR_FIGURES),
    /** Figures in rows and tables. */
    val numeric: TextStyle = body.copy(fontFeatureSettings = TABULAR_FIGURES),
    /** Drawn in capitals by `Overline`. */
    val overline: TextStyle =
        TypeTokens.caption2.style(FontWeight.Bold).copy(fontFamily = FontFamily.Monospace, letterSpacing = 1.2.sp)
)

private fun TokenType.style(weight: FontWeight = FontWeight.Normal) = TextStyle(
    fontFamily = FontFamily.SansSerif,
    fontWeight = weight,
    fontSize = size.sp,
    lineHeight = lineHeight.sp,
    // Exactly the line height on a single line too. "▲" comes from a taller font and would make its row higher.
    lineHeightStyle = LineHeightStyle(LineHeightStyle.Alignment.Center, LineHeightStyle.Trim.None)
)

/** What Material's own components use. */
internal fun NorviqTypography.toMaterial(): Typography {
    val label = subhead.copy(fontWeight = FontWeight.SemiBold)
    return Typography(
        displayLarge = display,
        displayMedium = display,
        displaySmall = display,
        headlineLarge = title1,
        headlineMedium = title2,
        headlineSmall = title3,
        titleLarge = title3,
        titleMedium = body.copy(fontWeight = FontWeight.SemiBold),
        titleSmall = label,
        bodyLarge = body,
        bodyMedium = subhead,
        bodySmall = caption,
        labelLarge = label,
        labelMedium = caption,
        labelSmall = caption2
    )
}
