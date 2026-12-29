package org.norviq.app.ui

import androidx.compose.animation.ContentTransform
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.recalculateWindowInsets
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.navigation3.rememberViewModelStoreNavEntryDecorator
import androidx.navigation3.runtime.NavEntry
import androidx.navigation3.runtime.rememberDecoratedNavEntries
import androidx.navigation3.runtime.rememberSaveableStateHolderNavEntryDecorator
import androidx.navigation3.ui.NavDisplay
import org.norviq.core.designsystem.theme.NorviqTheme
import org.norviq.core.navigation.AppDestination
import org.norviq.core.navigation.AppTab
import org.norviq.core.navigation.HubAction
import org.norviq.core.navigation.MoreHubModel
import org.norviq.core.navigation.NavigationResolver
import org.norviq.core.navigation.NorviqRoute
import org.norviq.core.navigation.PlanHubModel
import org.norviq.core.navigation.TabStacks

private val RailFromWidth = 600.dp
private const val FADE_MILLIS = 200

/** Text, so that Android can keep it. */
private val StacksSaver = Saver<TabStacks, String>(save = { it.toJson() }, restore = TabStacks::fromJson)

/**
 * The five tabs, each with a stack of its own that stays while another is open. All of it, and what the screens save
 * and their view models, is kept where this is called, so it goes with the session.
 *
 * [groupsEnabled] and [socialEnabled] are what the server has switched on. [quickQ] is the button of stage 5 above the
 * bar. [destination] is the screen for a destination, with what goes back from it.
 */
@Composable
internal fun TabShell(
    version: String,
    onOpenDebugMenu: (() -> Unit)?,
    modifier: Modifier = Modifier,
    groupsEnabled: Boolean = false,
    socialEnabled: Boolean = false,
    quickQ: (@Composable () -> Unit)? = null,
    destination: @Composable (AppDestination, onBack: () -> Unit) -> Unit = { opened, onBack ->
        PlaceholderScreen(stringResource(opened.title), onBack = onBack)
    }
) {
    var stacks by rememberSaveable(stateSaver = StacksSaver) { mutableStateOf(TabStacks()) }
    val entries = rememberEntries(stacks) { route ->
        // A screen that is fading out still gets taps, but it is no longer the one they are meant for.
        val change: (TabStacks.() -> TabStacks) -> Unit = { if (stacks.top == route) stacks = stacks.it() }
        val onAction: (HubAction) -> Unit = { action ->
            when (action) {
                is HubAction.Push -> change { push(action.destination) }

                is HubAction.SelectTab ->
                    NavigationResolver.target(action.request, groupsEnabled, socialEnabled)
                        ?.let { target -> change { open(target) } }
            }
        }
        when (route) {
            is NorviqRoute.Destination -> destination(route.destination) { change { back() } }

            is NorviqRoute.Root ->
                when (route.tab) {
                    AppTab.PLAN -> PlanHubScreen(PlanHubModel.sections(), onAction)

                    AppTab.MORE ->
                        MoreHubScreen(
                            // Stage 2 brings the profile.
                            account = MoreHubModel.account(username = null, email = null),
                            sections = MoreHubModel.sections(groupsEnabled, socialEnabled),
                            version = version,
                            onAction = onAction,
                            onOpenDebugMenu = onOpenDebugMenu?.let { open -> { if (stacks.top == route) open() } }
                        )

                    else -> PlaceholderScreen(stringResource(route.tab.title))
                }
        }
    }
    ShellLayout(stacks.selected, onTap = { stacks = stacks.tap(it) }, quickQ, modifier) {
        NavDisplay(
            entries = entries,
            transitionSpec = { fade() },
            popTransitionSpec = { fade() },
            onBack = { stacks = stacks.back() }
        )
    }
}

/** For screens and tabs alike. Navigation 3 takes 0.7 s for its own. */
private fun fade(): ContentTransform = fadeIn(tween(FADE_MILLIS)) togetherWith fadeOut(tween(FADE_MILLIS))

/**
 * The entries to show, the open screen last. Those of the other tabs are made too, so that a screen that goes while its
 * tab is not open takes its view models with it.
 */
@Composable
internal fun rememberEntries(
    stacks: TabStacks,
    screen: @Composable (NorviqRoute) -> Unit
): List<NavEntry<NorviqRoute>> {
    // An entry is made once and stays. It has to call the latest one, not the one it was made with.
    val currentScreen by rememberUpdatedState(screen)
    val decorators =
        listOf(
            rememberSaveableStateHolderNavEntryDecorator<NorviqRoute>(),
            rememberViewModelStoreNavEntryDecorator()
        )
    val entries =
        AppTab.entries.associateWith { tab ->
            key(tab.name) {
                rememberDecoratedNavEntries(stacks[tab], decorators) { route ->
                    // The key Navigation 3 would choose is the same for one destination in two tabs.
                    NavEntry(route, contentKey = "${tab.name} ${route.key}") {
                        // The back gesture shows it above the one before, which must not show through.
                        Box(Modifier.fillMaxSize().background(NorviqTheme.colors.page)) { currentScreen(it) }
                    }
                }
            }
        }
    return stacks.shown.flatMap(entries::getValue)
}

@Composable
private fun ShellLayout(
    selected: AppTab,
    onTap: (AppTab) -> Unit,
    quickQ: (@Composable () -> Unit)?,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit
) {
    val hasRail = LocalWindowInfo.current.containerDpSize.width >= RailFromWidth
    Row(modifier.fillMaxSize()) {
        if (hasRail) TabRail(selected, onTap)
        Column(Modifier.weight(1f)) {
            // The bar and the rail keep clear of the system on their own side. The rest is up to the screens.
            Box(Modifier.weight(1f).fillMaxWidth().recalculateWindowInsets()) {
                content()
                if (quickQ != null) {
                    Box(
                        Modifier
                            .align(Alignment.BottomEnd)
                            .windowInsetsPadding(WindowInsets.safeDrawing)
                            .padding(NorviqTheme.spacing.lg)
                    ) {
                        quickQ()
                    }
                }
            }
            if (!hasRail) TabBar(selected, onTap)
        }
    }
}
