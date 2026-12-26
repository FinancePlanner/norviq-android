package org.norviq.app

import org.norviq.core.common.AppLanguage
import org.norviq.core.common.Appearance

/** What the whole app shows. */
internal enum class Phase { SPLASH, SIGNED_OUT, SIGNED_IN, STORE_ERROR }

internal data class MainUiState(
    val phase: Phase,
    val appearance: Appearance,
    val language: AppLanguage,
    /** The splash has had its time and the saved session is still being read. */
    val isSlow: Boolean = false,
    /** [Phase.STORE_ERROR] is reading again or signing out. */
    val isWorking: Boolean = false,
    /** Not even signing out worked. What is left is to clear the app's data. */
    val signOutFailed: Boolean = false,
    /** Android refused to clear the app's data. */
    val clearFailed: Boolean = false,
    /** With [Phase.SIGNED_IN]: another one is another user, or the same one anew. */
    val sessionId: String? = null
)
