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
import org.norviq.app.start.SignOut
import org.norviq.app.start.SplashTime
import org.norviq.core.common.AppEnvironment
import org.norviq.core.common.BuildType
import org.norviq.core.data.auth.SignOutUseCase
import org.norviq.core.datastore.SessionState
import org.norviq.core.datastore.SettingsRepository

/** An extra of the launch intent that leaves out the splash. Only debug builds look at it. */
internal const val SKIP_SPLASH = "ui_test_skip_splash"

/** Equal to the same choice made on another screen, which a lambda would not be. [SessionAccess.signOut] compares. */
private data class ChangeEnvironment(val settings: SettingsRepository, val to: AppEnvironment) : suspend () -> Unit {
    override suspend fun invoke() = settings.setEnvironment(to)
}

@HiltViewModel
internal class MainViewModel @Inject constructor(
    /** Holds the extras of the launch intent too. */
    saved: SavedStateHandle,
    @BuildType buildType: String,
    private val session: SessionAccess,
    private val settings: SettingsRepository,
    splash: SplashTime,
    private val appData: AppData
) : ViewModel() {
    /** What the user has tried to get out of the session. */
    private data class WayOut(
        /** Where they are being signed out, on this screen's word. */
        val signingOutIn: Phase? = null,
        val signOutFailed: Boolean = false,
        val environmentFailed: Boolean = false,
        val clearFailed: Boolean = false
    )

    private val splashIsOver = MutableStateFlow(buildType == "debug" && saved.get<Boolean>(SKIP_SPLASH) == true)
    private val wayOut = MutableStateFlow(WayOut())

    val state: StateFlow<MainUiState> =
        combine(splashIsOver, session.current, session.reading, wayOut, settings.settings) {
                splashIsOver,
                session,
                reading,
                wayOut,
                settings
            ->
            val phase = if (splashIsOver) phaseOf(session.state, reading, wayOut) else Phase.SPLASH
            MainUiState(
                phase = phase,
                appearance = settings.appearance,
                language = settings.language,
                environment = settings.environment,
                isSlow = splashIsOver && phase == Phase.SPLASH,
                isWorking =
                    phase == wayOut.signingOutIn ||
                        (session.isEnding && phase.canEnd) ||
                        (phase == Phase.STORE_ERROR && reading.isRunning),
                signOutFailed = wayOut.signOutFailed,
                clearFailed = wayOut.clearFailed,
                environmentFailed = wayOut.environmentFailed,
                sessionId = (session.state as? SessionState.SignedIn)?.sessionId.takeIf { phase == Phase.SIGNED_IN },
                visit = session.visit
            )
        }.combine(session.notices.notice) { state, notice ->
            state.copy(notice = notice)
        }.stateIn(
            viewModelScope,
            SharingStarted.Eagerly,
            settings.settings.value.run { MainUiState(Phase.SPLASH, appearance, language, environment) }
        )

    init {
        viewModelScope.launch {
            if (!splashIsOver.value) splash.pass()
            splashIsOver.value = true
        }
        viewModelScope.launch { forgetFailuresOfTheLastSession() }
    }

    /** That signing out has failed is told to whoever it happened to, not to who comes next. */
    private suspend fun forgetFailuresOfTheLastSession() {
        var last: String? = null
        session.current.collect { (now) ->
            val current = (now as? SessionState.SignedIn)?.sessionId
            if (now == SessionState.SignedOut || (last != null && current != last)) {
                wayOut.update { it.copy(signOutFailed = false, clearFailed = false) }
            }
            if (current != null && current != last) wayOut.update { it.copy(environmentFailed = false) }
            last = current
        }
    }

    private fun phaseOf(session: SessionState, reading: Reading, wayOut: WayOut) = when (session) {
        // The read has ended after all, while the user is waiting to be signed out.
        is SessionState.SignedIn -> if (wayOut.signingOutIn == Phase.STORE_ERROR) Phase.STORE_ERROR else Phase.SIGNED_IN

        SessionState.SignedOut -> Phase.SIGNED_OUT

        SessionState.Unknown -> if (reading.hasFailed) Phase.STORE_ERROR else Phase.SPLASH
    }

    /** Whether there is, or may be, a session to end. */
    private val Phase.canEnd get() = this == Phase.SIGNED_IN || this == Phase.STORE_ERROR

    fun readAgain() = session.read()

    /**
     * Ends the session [sessionId], the one the button was shown in. The button can be pressed a last time while its
     * screen goes, and then it does nothing. None is for [Phase.STORE_ERROR], where nobody knows which it is: signing
     * out is the way out there, for it works without the Keystore.
     *
     * [source] is what asked for it, if that was a screen of the user's.
     */
    fun signOut(sessionId: String? = null, source: SignOutUseCase.Source? = null) =
        endSession(sessionId, source = source)

    /** The user has read why they have to sign in again. */
    fun dismissNotice() = session.notices.dismiss()

    fun onDismissSignOutFailure() = wayOut.update { it.copy(signOutFailed = false) }

    /**
     * Ends the session [sessionId] first, for the tokens belong to the environment they are from. The environment stays
     * if that fails, and also if the process ends in between: then nobody is signed in, and the old one is shown.
     */
    fun changeEnvironment(environment: AppEnvironment, sessionId: String?) {
        val now = state.value
        if (now.phase == Phase.SIGNED_IN && environment != now.environment) {
            endSession(sessionId, ChangeEnvironment(settings, environment))
        }
    }

    private fun endSession(
        sessionId: String?,
        follow: (suspend () -> Unit)? = null,
        source: SignOutUseCase.Source? = null
    ) {
        val now = state.value
        if (!now.phase.canEnd || now.sessionId != sessionId) return
        // Pressed twice before the screen could show that it is working.
        if (wayOut.value.signingOutIn != null) return
        val ending = session.signOut(follow, source)
        wayOut.update { it.copy(signingOutIn = now.phase) }
        viewModelScope.launch {
            val result = ending.await()
            wayOut.update {
                it.copy(
                    signingOutIn = null,
                    signOutFailed = result == SignOut.FAILED,
                    environmentFailed = result == SignOut.FOLLOW_UP_FAILED
                )
            }
        }
    }

    /** For a session file that can be neither read nor, as signing out has shown, replaced. Android can refuse it. */
    fun clearAppData() {
        if (state.value.phase != Phase.STORE_ERROR || !wayOut.value.signOutFailed) return
        val hasWorked = appData.clear()
        wayOut.update { it.copy(clearFailed = !hasWorked) }
    }
}
