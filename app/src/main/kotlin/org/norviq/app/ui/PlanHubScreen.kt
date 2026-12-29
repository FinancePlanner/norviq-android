package org.norviq.app.ui

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import org.norviq.core.navigation.AppTab
import org.norviq.core.navigation.HubAction
import org.norviq.core.navigation.HubSection

/** The Plan tab: goals, the future and tax. */
@Composable
internal fun PlanHubScreen(sections: List<HubSection>, onAction: (HubAction) -> Unit, modifier: Modifier = Modifier) {
    ScreenFrame(stringResource(AppTab.PLAN.title), modifier) {
        HubSections(sections, onAction)
    }
}
