package org.norviq.core.designsystem.component

import androidx.annotation.StringRes
import androidx.compose.runtime.Composable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import org.norviq.core.designsystem.R
import org.norviq.core.designsystem.theme.NorviqTheme

/** The direction of a change. A component shows it by [glyph] and speaks it; the colour only repeats it. */
enum class Trend(internal val glyph: String, @StringRes private val spokenRes: Int) {
    GAIN("▲", R.string.ds_up),
    LOSS("▼", R.string.ds_down),
    FLAT("–", R.string.ds_unchanged);

    /** "up 3.2%". */
    @Composable
    @ReadOnlyComposable
    internal fun spoken(change: String): String = stringResource(spokenRes, change)

    internal val color: Color
        @Composable @ReadOnlyComposable
        get() = when (this) {
            GAIN -> NorviqTheme.colors.gain
            LOSS -> NorviqTheme.colors.loss
            FLAT -> NorviqTheme.colors.flat
        }
}
