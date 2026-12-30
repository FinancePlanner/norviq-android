package org.norviq.core.ui

import org.norviq.core.designsystem.component.ToastStyle

/** What a `ToastBanner` shows, as a screen keeps it in its state. */
data class ToastMessage(val text: UiText, val style: ToastStyle)
