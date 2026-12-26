package org.norviq.app

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import org.norviq.app.start.AppData
import org.norviq.app.start.Reading
import org.norviq.app.start.SessionAccess
import org.norviq.app.start.SplashTime
import org.norviq.core.common.BuildType
import org.norviq.core.datastore.SessionState
import org.norviq.core.datastore.SettingsRepository

/** An extra of the launch intent that leaves out the splash. Only debug builds look at it. */
internal const val SKIP_SPLASH = "ui_test_skip_splash"

@HiltViewModel
internal class MainViewModel @Inject constructor(
    /** Holds the extras of the launch intent too. */
    saved: SavedStateHandle,
    @BuildType buildType: String,
    private val session: SessionAccess,
    settings: SettingsRepository,
    splash: SplashTime,
    private val appData: AppData
) : ViewModel() {
    /** What the user has tried on [Phase.STORE_ERROR], apart from reading again. */
    private data class WayOut(
        val isSigningOut: Boolean = false,
        val signOutFailed: Boolean = false,
        val clearFailed: Boolean = false
    )

    private val splashIsOver = MutableStateFlow(buildType == "debug" && saved.get<Boolean>(SKIP_SPLASH) == true)
    private val wayOut = MutableStateFlow(WayOut())

    val state: StateFlow<MainUiState> =
        combine(splashIsOver, session.state, session.reading, wayOut, settings.settings) {
                splashIsOver,
                session,
                reading,
                wayOut,
                settings
            ->
            val phase = if (splashIsOver) phaseOf(session, reading, wayOut) else Phase.SPLASH
            MainUiState(
                phase = phase,
                appearance = settings.appearance,
                language = settings.language,
                isSlow = splashIsOver && phase == Phase.SPLASH,
                isWorking = phase == Phase.STORE_ERROR && (reading.isRunning || wayOut.isSigningOut),
                signOutFailed = wayOut.signOutFailed,
                clearFailed = wayOut.clearFailed,
                sessionId = (session as? SessionState.SignedIn)?.sessionId.takeIf { phase == Phase.SIGNED_IN }
            )
        }.stateIn(
            viewModelScope,
            SharingStarted.Eagerly,
            settings.settings.value.run { MainUiState(Phase.SPLASH, appearance, language) }
        )

    init {
        viewModelScope.launch {
            if (!splashIsOver.value) splash.pass()
            splashIsOver.value = true
        }
    }

    private fun phaseOf(session: SessionState, reading: Reading, wayOut: WayOut) = when (session) {
        // The read has ended after all, while the user is waiting to be signed out.
        is SessionState.SignedIn -> if (wayOut.isSigningOut) Phase.STORE_ERROR else Phase.SIGNED_IN

        SessionState.SignedOut -> Phase.SIGNED_OUT

        SessionState.Unknown -> if (reading.hasFailed) Phase.STORE_ERROR else Phase.SPLASH
    }

    fun readAgain() = session.read()

    /**
     * The way out when the session cannot be opened, for it works without the Keystore. Only then: the button can be
     * pressed a last time just as the session is there after all.
     */
    fun signOut() {
        if (state.value.phase != Phase.STORE_ERROR || wayOut.value.isSigningOut) return
        wayOut.update { it.copy(isSigningOut = true) }
        viewModelScope.launch {
            val hasWorked = session.signOut()
            wayOut.update { it.copy(isSigningOut = false, signOutFailed = !hasWorked) }
        }
    }

    /** For a session file that can be neither read nor, as signing out has shown, replaced. Android can refuse it. */
    fun clearAppData() {
        if (state.value.phase != Phase.STORE_ERROR || !wayOut.value.signOutFailed) return
        val hasWorked = appData.clear()
        wayOut.update { it.copy(clearFailed = !hasWorked) }
    }
}
