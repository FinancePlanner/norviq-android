package org.norviq.core.designsystem.theme

import androidx.compose.material3.ColorScheme
import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver

/** The colours of one theme, by what they are for. */
@Immutable
data class NorviqColors(
    /** Gold: the primary action, selection and focus. Never money. */
    val tint: Color,
    val tintSoft: Color,
    val tintSecondary: Color,
    /** Text and icons on [tint]. */
    val onTint: Color,
    val page: Color,
    val card: Color,
    val cardElevated: Color,
    val topBar: Color,
    val text: Color,
    val textSecondary: Color,
    val textTertiary: Color,
    val textDisabled: Color,
    val separator: Color,
    /** The outline of a card. Translucent, so it works on every surface. */
    val hairline: Color,
    /** The outline of a field or another control. */
    val controlBorder: Color,
    val fillTertiary: Color,
    /** With [loss] and [flat], the direction of money. Never the only thing that shows it. */
    val gain: Color,
    val loss: Color,
    val flat: Color,
    val info: Color,
    val warning: Color,
    val scrim: Color
)

internal val LightColors = norviqColors { light }
internal val DarkColors = norviqColors { dark }

private fun norviqColors(value: TokenColor.() -> Color) = NorviqColors(
    tint = ColorTokens.accentAction.value(),
    tintSoft = ColorTokens.accentWashIos.value(),
    tintSecondary = ColorTokens.accentSecondary.value(),
    onTint = ColorTokens.textOnAccent.value(),
    page = ColorTokens.surfacePage.value(),
    card = ColorTokens.surfaceCard.value(),
    cardElevated = ColorTokens.surfaceRaised.value(),
    topBar = ColorTokens.surfaceChrome.value(),
    text = ColorTokens.textPrimary.value(),
    textSecondary = ColorTokens.textSecondary.value(),
    textTertiary = ColorTokens.textTertiary.value(),
    textDisabled = ColorTokens.textDisabled.value(),
    separator = ColorTokens.borderSeparator.value(),
    hairline = ColorTokens.borderHairline.value(),
    controlBorder = ColorTokens.borderControl.value(),
    fillTertiary = ColorTokens.surfaceTertiaryFill.value(),
    gain = ColorTokens.dataGain.value(),
    loss = ColorTokens.dataLoss.value(),
    flat = ColorTokens.dataFlat.value(),
    info = ColorTokens.dataInfo.value(),
    warning = ColorTokens.dataWarning.value(),
    scrim = ColorTokens.surfaceScrim.value()
)

/**
 * The colours of Material's own components. Every role is set: one left out would show Material's purple.
 * [inverse] is the other theme, for a snackbar.
 */
internal fun NorviqColors.toMaterial(inverse: NorviqColors): ColorScheme {
    val selected = tintSoft.compositeOver(card)
    return ColorScheme(
        primary = tint,
        onPrimary = onTint,
        primaryContainer = selected,
        onPrimaryContainer = text,
        inversePrimary = inverse.tint,
        secondary = tint,
        onSecondary = onTint,
        secondaryContainer = selected,
        onSecondaryContainer = text,
        tertiary = tint,
        onTertiary = onTint,
        tertiaryContainer = selected,
        onTertiaryContainer = text,
        background = page,
        onBackground = text,
        surface = card,
        onSurface = text,
        surfaceVariant = cardElevated,
        onSurfaceVariant = textSecondary,
        // The same as `surface`: elevation adds no tint.
        surfaceTint = card,
        inverseSurface = inverse.card,
        inverseOnSurface = inverse.text,
        error = loss,
        onError = onTint,
        errorContainer = cardElevated,
        onErrorContainer = loss,
        outline = controlBorder,
        outlineVariant = separator,
        scrim = scrim,
        surfaceBright = card,
        surfaceDim = page,
        surfaceContainer = topBar,
        surfaceContainerHigh = cardElevated,
        surfaceContainerHighest = cardElevated,
        surfaceContainerLow = card,
        surfaceContainerLowest = card,
        primaryFixed = tint,
        primaryFixedDim = tint,
        onPrimaryFixed = onTint,
        onPrimaryFixedVariant = onTint,
        secondaryFixed = tint,
        secondaryFixedDim = tint,
        onSecondaryFixed = onTint,
        onSecondaryFixedVariant = onTint,
        tertiaryFixed = tint,
        tertiaryFixedDim = tint,
        onTertiaryFixed = onTint,
        onTertiaryFixedVariant = onTint
    )
}
