package org.norviq.core.ui

import androidx.compose.runtime.staticCompositionLocalOf

/**
 * Whether the app lock covers the signed-in screens. The lock is a window of its own, and a window that is opened after
 * it would be above it.
 *
 * So every signed-in screen that opens a dialog, a sheet, a popup or a menu has to obey this: it opens none while it is
 * true, and opens it when it turns false. The app provides it around the signed-in content.
 */
val LocalAppCovered = staticCompositionLocalOf { false }
