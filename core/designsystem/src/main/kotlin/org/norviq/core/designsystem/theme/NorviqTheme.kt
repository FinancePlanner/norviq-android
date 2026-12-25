package org.norviq.core.designsystem.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.staticCompositionLocalOf
import org.norviq.core.common.Appearance

private val LocalColors = staticCompositionLocalOf<NorviqColors> { error("No NorviqTheme") }
private val DefaultSpacing = Spacing()
private val DefaultShapes = NorviqShapes()
private val DefaultTypography = NorviqTypography()

/** The app's theme. The palette is the brand's, so it takes no colours from the wallpaper. */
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
        colorScheme = colors.toMaterial(inverse = if (dark) LightColors else DarkColors),
        shapes = DefaultShapes.toMaterial(),
        typography = DefaultTypography.toMaterial()
    ) {
        CompositionLocalProvider(
            LocalColors provides colors,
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

    val spacing: Spacing get() = DefaultSpacing

    val shapes: NorviqShapes get() = DefaultShapes

    val typography: NorviqTypography get() = DefaultTypography
}
