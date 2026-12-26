package org.norviq.app.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.norviq.core.navigation.AppTab

/** The labels grow no further, as in Android's own bar: five of them share the width of the phone. */
private const val LARGEST_LABEL = 1.3f

/** At the bottom of a phone. */
@Composable
internal fun TabBar(selected: AppTab, onTap: (AppTab) -> Unit, modifier: Modifier = Modifier) {
    NavigationBar(
        modifier,
        windowInsets = WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal + WindowInsetsSides.Bottom)
    ) {
        AppTab.entries.forEach { tab ->
            NavigationBarItem(
                selected = tab == selected,
                onClick = { onTap(tab) },
                icon = { TabIcon(tab) },
                label = { TabLabel(tab) }
            )
        }
    }
}

/** At the side of anything wider. It scrolls, because a phone on its side is not high enough for five. */
@Composable
internal fun TabRail(selected: AppTab, onTap: (AppTab) -> Unit, modifier: Modifier = Modifier) {
    NavigationRail(
        modifier,
        windowInsets = WindowInsets.safeDrawing.only(WindowInsetsSides.Vertical + WindowInsetsSides.Start)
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
                    label = { TabLabel(tab) }
                )
            }
        }
    }
}

@Composable
private fun TabIcon(tab: AppTab) = Icon(painterResource(tab.icon), contentDescription = null)

/** On one line, and smaller if it does not fit. */
@Composable
private fun TabLabel(tab: AppTab) {
    val density = LocalDensity.current
    CompositionLocalProvider(
        LocalDensity provides Density(density.density, density.fontScale.coerceAtMost(LARGEST_LABEL))
    ) {
        Text(
            stringResource(tab.title),
            autoSize = TextAutoSize.StepBased(minFontSize = 8.sp, maxFontSize = LocalTextStyle.current.fontSize),
            maxLines = 1
        )
    }
}
