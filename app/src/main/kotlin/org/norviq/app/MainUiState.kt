package org.norviq.app

import org.norviq.core.common.AppEnvironment
import org.norviq.core.common.AppLanguage
import org.norviq.core.common.Appearance

/** What the whole app shows. */
internal enum class Phase { SPLASH, SIGNED_OUT, SIGNED_IN, STORE_ERROR }

/** Why the user has to sign in again, where it was not their own choice. */
internal enum class SessionNotice { SESSION_EXPIRED, TOO_MANY_CODE_ATTEMPTS }

internal data class MainUiState(
    val phase: Phase,
    val appearance: Appearance,
    val language: AppLanguage,
    val environment: AppEnvironment,
    /** The splash has had its time and the saved session is still being read. */
    val isSlow: Boolean = false,
    /** Reading again on [Phase.STORE_ERROR], or signing out. */
    val isWorking: Boolean = false,
    /** On [Phase.STORE_ERROR], what is left then is to clear the app's data. */
    val signOutFailed: Boolean = false,
    /** Signing out has worked, but the environment is the old one: not saved, or chosen while signing out. */
    val environmentFailed: Boolean = false,
    /** Android refused to clear the app's data. */
    val clearFailed: Boolean = false,
    /** With [Phase.SIGNED_IN]: another one is another user, or the same one anew. */
    val sessionId: String? = null,
    /** With [Phase.SIGNED_OUT]: another one belongs to another person, or to the same one after a sign-in. */
    val visit: String = "",
    /** Until the user has read it. */
    val notice: SessionNotice? = null
)
