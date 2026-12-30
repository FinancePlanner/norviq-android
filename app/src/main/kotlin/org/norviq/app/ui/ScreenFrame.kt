package org.norviq.app.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.Hyphens
import androidx.compose.ui.unit.dp
import org.norviq.app.R
import org.norviq.core.designsystem.component.sizeThatFits
import org.norviq.core.designsystem.theme.NorviqTheme

/** Of its usual size. A word that is still too long is hyphenated, if the phone can do that. */
private const val SMALLEST_TITLE = 0.7f

/**
 * A screen in a tab: its title, with an arrow back if there is an [onBack], and [content] that scrolls below it. The
 * title is no Material top bar, because that has a fixed height and would cut off large text.
 */
@Composable
internal fun ScreenFrame(
    title: String,
    modifier: Modifier = Modifier,
    onBack: (() -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit
) {
    val spacing = NorviqTheme.spacing
    Column(modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing.only(TopAndSides))) {
        Row(
            Modifier
                .fillMaxWidth()
                .heightIn(min = 64.dp)
                .padding(start = if (onBack == null) spacing.lg else spacing.xs, end = spacing.lg),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (onBack != null) {
                IconButton(onBack) {
                    Icon(painterResource(R.drawable.app_ic_arrow_back), stringResource(R.string.app_back))
                }
            }
            BoxWithConstraints(Modifier.weight(1f)) {
                val style = NorviqTheme.typography.pageTitle
                Text(
                    title,
                    Modifier.semantics { heading() },
                    fontSize = sizeThatFits(title.split(' '), style, maxWidth, SMALLEST_TITLE),
                    style = style.copy(hyphens = Hyphens.Auto)
                )
            }
        }
        Column(
            Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Bottom))
                .padding(start = spacing.lg, end = spacing.lg, bottom = spacing.lg),
            verticalArrangement = Arrangement.spacedBy(spacing.lg),
            content = content
        )
    }
}

private val TopAndSides = WindowInsetsSides.Top + WindowInsetsSides.Horizontal
