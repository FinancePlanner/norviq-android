package org.norviq.core.designsystem.component

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.Hyphens
import androidx.compose.ui.unit.dp
import org.norviq.core.designsystem.theme.NorviqTheme

/** Of its usual size. A word that is still too long is hyphenated, if the phone can do that. */
private const val SMALLEST_TITLE = 0.7f

/**
 * The top of a page: what it belongs to, its title and, only if it says something new, a [subtitle]. A screen reader
 * reads the three as one heading. [trailing] is for a button or a chip beside them.
 */
@Composable
fun PageHeader(
    eyebrow: String,
    title: String,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    trailing: @Composable () -> Unit = {}
) {
    val colors = NorviqTheme.colors
    Row(modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(NorviqTheme.spacing.md)) {
        Column(
            Modifier.weight(1f).semantics(mergeDescendants = true) { heading() },
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Overline(eyebrow)
            BoxWithConstraints {
                val style = NorviqTheme.typography.pageTitle
                Text(
                    title,
                    fontSize = sizeThatFits(title.split(' '), style, maxWidth, SMALLEST_TITLE),
                    style = style.copy(hyphens = Hyphens.Auto)
                )
            }
            if (subtitle != null) {
                Text(subtitle, color = colors.textSecondary, style = NorviqTheme.typography.subhead)
            }
        }
        trailing()
    }
}
