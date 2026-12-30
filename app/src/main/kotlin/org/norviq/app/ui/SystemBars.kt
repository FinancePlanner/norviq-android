package org.norviq.app.ui

import android.graphics.Color
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import org.norviq.core.designsystem.theme.NorviqTheme

/** Draws the page behind the system bars, as Android 15 does anyway, with icons that can be seen on it. */
@Composable
internal fun ComponentActivity.PageBehindSystemBars() {
    val isDark = NorviqTheme.isDark
    DisposableEffect(isDark) {
        val style = SystemBarStyle.auto(Color.TRANSPARENT, Color.TRANSPARENT) { isDark }
        enableEdgeToEdge(statusBarStyle = style, navigationBarStyle = style)
        onDispose { }
    }
}
