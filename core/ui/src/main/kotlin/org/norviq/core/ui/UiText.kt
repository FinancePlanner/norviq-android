package org.norviq.core.ui

import android.content.Context
import android.content.res.Resources
import androidx.annotation.StringRes
import androidx.compose.runtime.Composable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.ui.platform.LocalResources

/** A text for the screen, from a view model that has no Context. */
sealed interface UiText {
    /** A string of ours, with what goes into its placeholders. */
    data class Res(@StringRes val id: Int, val args: List<Any> = emptyList()) : UiText

    /** What somebody else wrote, such as the reason that the server gives. */
    data class Raw(val text: String) : UiText

    fun resolve(context: Context): String = read(context.resources)
}

/** [UiText.resolve] on a screen: it is read again when the language changes. */
@Composable
@ReadOnlyComposable
fun UiText.asString(): String = read(LocalResources.current)

// The strings of Android take their arguments only so, and there are few.
@Suppress("SpreadOperator")
private fun UiText.read(resources: Resources): String = when (this) {
    is UiText.Raw -> text

    // Without arguments nothing is formatted, so a percent sign stays one.
    is UiText.Res -> if (args.isEmpty()) resources.getString(id) else resources.getString(id, *args.toTypedArray())
}
