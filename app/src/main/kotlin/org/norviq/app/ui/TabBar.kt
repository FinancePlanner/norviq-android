package org.norviq.app.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import org.norviq.core.designsystem.component.sizeThatFits
import org.norviq.core.navigation.AppTab

/** The labels grow no further, as in Android's own bar: five of them share the width of the phone. */
private const val LARGEST_LABEL = 1.3f

/** Of its usual size. */
private const val SMALLEST_LABEL = 0.7f

/** What `NavigationBar` leaves between two items. */
private val ItemGap = 8.dp

/** Not the keyboard, which covers the bar. */
private val systemInsets @Composable get() = WindowInsets.systemBars.union(WindowInsets.displayCutout)

/** At the bottom of a phone. */
@Composable
internal fun TabBar(selected: AppTab, onTap: (AppTab) -> Unit, modifier: Modifier = Modifier) {
    val insets = systemInsets.only(WindowInsetsSides.Horizontal + WindowInsetsSides.Bottom)
    BoxWithConstraints(modifier) {
        val sides = insets.asPaddingValues().run {
            calculateLeftPadding(LayoutDirection.Ltr) + calculateRightPadding(LayoutDirection.Ltr)
        }
        val tabs = AppTab.entries
        val labelSize =
            sizeThatFits(
                texts = tabs.map { stringResource(it.title) },
                style = LabelStyle,
                width = (maxWidth - sides - ItemGap * (tabs.size - 1)) / tabs.size,
                smallest = SMALLEST_LABEL,
                density = labelDensity()
            )
        NavigationBar(windowInsets = insets) {
            tabs.forEach { tab ->
                NavigationBarItem(
                    selected = tab == selected,
                    onClick = { onTap(tab) },
                    icon = { TabIcon(tab) },
                    label = { TabLabel(tab, labelSize) }
                )
            }
        }
    }
}

/** At the side of anything wider. It scrolls, because a phone on its side is not high enough for five. */
@Composable
internal fun TabRail(selected: AppTab, onTap: (AppTab) -> Unit, modifier: Modifier = Modifier) {
    NavigationRail(
        modifier,
        windowInsets = systemInsets.only(WindowInsetsSides.Vertical + WindowInsetsSides.Start)
    ) {
        Column(
            Modifier.verticalScroll(rememberScrollState()).selectableGroup(),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            AppTab.entries.forEach { tab ->
                NavigationRailItem(
                    selected = tab == selected,
                    onClick = { onTap(tab) },
                    icon = { TabIcon(tab) },
                    // The rail is as wide as its longest label.
                    label = { TabLabel(tab, LabelStyle.fontSize) }
                )
            }
        }
    }
}

@Composable
private fun TabIcon(tab: AppTab) = Icon(painterResource(tab.icon), contentDescription = null)

private val LabelStyle
    @Composable @ReadOnlyComposable
    get() = MaterialTheme.typography.labelMedium

@Composable
@ReadOnlyComposable
private fun labelDensity() = LocalDensity.current.run { Density(density, fontScale.coerceAtMost(LARGEST_LABEL)) }

@Composable
private fun TabLabel(tab: AppTab, size: TextUnit) {
    CompositionLocalProvider(LocalDensity provides labelDensity()) {
        Text(stringResource(tab.title), fontSize = size, maxLines = 1, style = LabelStyle)
    }
}
