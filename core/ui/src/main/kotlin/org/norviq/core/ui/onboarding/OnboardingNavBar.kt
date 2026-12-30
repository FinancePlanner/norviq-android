package org.norviq.core.ui.onboarding

import androidx.annotation.DrawableRes
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import org.norviq.core.designsystem.R as Ds
import org.norviq.core.designsystem.theme.NorviqTheme
import org.norviq.core.ui.R

private const val DIVIDER_ALPHA = 0.2f

/** The bar at the top of a step: back, and the title with its [icon] in the middle. */
@Composable
fun OnboardingNavBar(title: String, @DrawableRes icon: Int, onBack: () -> Unit, modifier: Modifier = Modifier) {
    val colors = NorviqTheme.colors
    val spacing = NorviqTheme.spacing
    Column(modifier.fillMaxWidth().background(colors.topBar)) {
        BackAndTitle(
            modifier = Modifier
                .fillMaxWidth()
                .windowInsetsPadding(
                    WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal + WindowInsetsSides.Top)
                )
                .padding(horizontal = spacing.lg)
                .padding(top = 20.dp, bottom = spacing.md),
            back = {
                TextButton(
                    onClick = onBack,
                    modifier = Modifier.heightIn(min = 48.dp),
                    contentPadding = PaddingValues(end = spacing.sm)
                ) {
                    Icon(
                        painterResource(Ds.drawable.ds_ic_chevron_left),
                        contentDescription = null,
                        Modifier.size(20.dp)
                    )
                    Text(stringResource(R.string.back), style = NorviqTheme.typography.subhead)
                }
            },
            title = {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(spacing.sm),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(painterResource(icon), contentDescription = null, Modifier.size(20.dp), tint = colors.tint)
                    Text(
                        title,
                        Modifier.weight(1f, fill = false).semantics { heading() },
                        style = NorviqTheme.typography.subhead.copy(fontWeight = FontWeight.SemiBold),
                        textAlign = TextAlign.Center
                    )
                }
            }
        )
        HorizontalDivider(color = colors.separator.copy(alpha = colors.separator.alpha * DIVIDER_ALPHA))
    }
}

/**
 * [title] in the middle of the bar, beside [back]. Where it does not fit there on one line, as with large text on a
 * small phone, it gets a line of its own below.
 */
@Composable
private fun BackAndTitle(back: @Composable () -> Unit, title: @Composable () -> Unit, modifier: Modifier = Modifier) {
    Layout(contents = listOf(back, title), modifier = modifier) { (backs, titles), constraints ->
        val loose = constraints.copy(minWidth = 0, minHeight = 0)
        val button = backs.single().measure(loose)
        val width = constraints.maxWidth
        // As much is kept free on the right as the button takes on the left.
        val between = (width - 2 * button.width).coerceAtLeast(0)
        val heading = titles.single()
        val isBeside = heading.maxIntrinsicWidth(constraints.maxHeight) <= between
        val name = heading.measure(loose.copy(maxWidth = if (isBeside) between else width))
        val height = if (isBeside) maxOf(button.height, name.height) else button.height + name.height
        layout(width, height) {
            button.placeRelative(0, if (isBeside) (height - button.height) / 2 else 0)
            name.placeRelative((width - name.width) / 2, if (isBeside) (height - name.height) / 2 else button.height)
        }
    }
}
