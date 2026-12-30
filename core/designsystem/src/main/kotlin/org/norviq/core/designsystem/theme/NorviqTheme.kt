package org.norviq.core.designsystem.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import org.norviq.core.common.Appearance

private val LocalColors = staticCompositionLocalOf<NorviqColors> { error("No NorviqTheme") }
private val DefaultSpacing = Spacing()
private val DefaultShapes = NorviqShapes()
private val DefaultTypography = NorviqTypography()

// Built once: a new object on each recomposition would recompose everything that reads it.
private val LightScheme = LightColors.toMaterial(inverse = DarkColors)
private val DarkScheme = DarkColors.toMaterial(inverse = LightColors)
private val MaterialShapes = DefaultShapes.toMaterial()
private val MaterialTypography = DefaultTypography.toMaterial()

/**
 * The app's theme. The palette is the brand's, so it takes no colours from the wallpaper.
 *
 * Everything in it is left-to-right, dialogs and sheets too, because the direction follows the language of the strings
 * and both are. On an Arabic phone they are English, and a right-to-left paragraph would show "−€5.00" as "€5.00−".
 */
@Composable
fun NorviqTheme(appearance: Appearance = Appearance.SYSTEM, content: @Composable () -> Unit) {
    val dark =
        when (appearance) {
            Appearance.SYSTEM -> isSystemInDarkTheme()
            Appearance.LIGHT -> false
            Appearance.DARK -> true
        }
    val colors = if (dark) DarkColors else LightColors
    MaterialTheme(
        colorScheme = if (dark) DarkScheme else LightScheme,
        shapes = MaterialShapes,
        typography = MaterialTypography
    ) {
        CompositionLocalProvider(
            LocalColors provides colors,
            LocalLayoutDirection provides LayoutDirection.Ltr,
            // Material leaves text outside a Surface black, in the dark theme too.
            LocalContentColor provides colors.text,
            content = content
        )
    }
}

object NorviqTheme {
    val colors: NorviqColors
        @Composable @ReadOnlyComposable
        get() = LocalColors.current

    /** Whether the app is dark, which it can be while the phone is light. Resources with `-night` cannot tell. */
    val isDark: Boolean
        @Composable @ReadOnlyComposable
        get() = LocalColors.current === DarkColors

    val spacing: Spacing get() = DefaultSpacing

    val shapes: NorviqShapes get() = DefaultShapes

    val typography: NorviqTypography get() = DefaultTypography
}
