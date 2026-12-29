package org.norviq.app.ui

import org.norviq.core.common.AppEnvironment
import org.norviq.core.common.AppLanguage
import org.norviq.core.common.Appearance

/** What the debug menu can do. [environments] are those that this build can be in. */
internal class DebugActions(
    val environments: List<AppEnvironment>,
    val onEnvironment: (AppEnvironment) -> Unit,
    val onLanguage: (AppLanguage) -> Unit,
    val onAppearance: (Appearance) -> Unit,
    val onSignOut: () -> Unit
)
