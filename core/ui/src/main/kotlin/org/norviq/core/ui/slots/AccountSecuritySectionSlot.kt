package org.norviq.core.ui.slots

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier

/** The security part of the settings, which the sign-in feature has and the settings show. */
interface AccountSecuritySectionSlot {
    @Composable
    fun Content(onOpenSecurityCode: () -> Unit, modifier: Modifier)
}
