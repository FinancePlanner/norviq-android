package org.norviq.core.designsystem.component

import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import org.norviq.core.designsystem.theme.NorviqTheme

/** A small label above a title or a figure. It is drawn in capitals and spoken as written. */
@Composable
fun Overline(text: String, modifier: Modifier = Modifier) {
    Text(
        text.uppercase(),
        modifier.semantics { contentDescription = text },
        color = NorviqTheme.colors.textSecondary,
        style = NorviqTheme.typography.overline
    )
}
