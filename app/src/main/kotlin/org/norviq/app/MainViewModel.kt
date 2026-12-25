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
    private data class SigningOut(val isRunning: Boolean = false, val hasFailed: Boolean = false)

    private val splashIsOver = MutableStateFlow(buildType == "debug" && saved.get<Boolean>(SKIP_SPLASH) == true)
    private val signingOut = MutableStateFlow(SigningOut())

    val state: StateFlow<MainUiState> =
        combine(splashIsOver, session.state, session.reading, signingOut, settings.settings) {
                splashIsOver,
                session,
                reading,
                signingOut,
                settings
            ->
            val phase = if (splashIsOver) phaseOf(session, reading) else Phase.SPLASH
            MainUiState(
                phase = phase,
                appearance = settings.appearance,
                language = settings.language,
                isSlow = splashIsOver && phase == Phase.SPLASH,
                isWorking = phase == Phase.STORE_ERROR && (reading.isRunning || signingOut.isRunning),
                signOutFailed = signingOut.hasFailed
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

    private fun phaseOf(session: SessionState, reading: Reading) = when (session) {
        is SessionState.SignedIn -> Phase.SIGNED_IN
        SessionState.SignedOut -> Phase.SIGNED_OUT
        SessionState.Unknown -> if (reading.hasFailed) Phase.STORE_ERROR else Phase.SPLASH
    }

    fun readAgain() = session.read()

    /** Works without the Keystore, so it is also the way out when the session cannot be opened. */
    fun signOut() {
        if (signingOut.value.isRunning) return
        signingOut.value = SigningOut(isRunning = true)
        viewModelScope.launch { signingOut.value = SigningOut(hasFailed = !session.signOut()) }
    }

    /** For a session file that can be neither read nor replaced. Android ends the app. */
    fun clearAppData() {
        appData.clear()
    }
}
