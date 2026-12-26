package org.norviq.app.ui

import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.updateTransition
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.SaveableStateHolder
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import org.norviq.app.MainUiState
import org.norviq.app.Phase
import org.norviq.app.R
import org.norviq.core.designsystem.theme.NorviqTheme

/** As on iOS, where the splash fades into what comes next. */
private const val FADE_MILLIS = 400

/** What is on the screen. The next session is another screen, even if nothing was shown between the two. */
private data class Shown(val phase: Phase, val sessionId: String?) {
    /** What screens save is found again by this, also in the next process. There an enum has another hash. */
    val key: String get() = "${phase.name} ${sessionId.orEmpty()}"
}

@Composable
internal fun NorviqApp(
    state: MainUiState,
    onReadAgain: () -> Unit,
    onSignOut: () -> Unit,
    onClearAppData: () -> Unit,
    modifier: Modifier = Modifier,
    // Task 12 puts the tabs here.
    signedIn: @Composable () -> Unit = { Placeholder(stringResource(R.string.app_signed_in)) }
) {
    val current = Shown(state.phase, state.sessionId)
    Surface(modifier.fillMaxSize(), color = NorviqTheme.colors.page) {
        val sessions = rememberSessionStates(current)
        val transition = updateTransition(current, label = "phase")
        transition.Crossfade(animationSpec = tween(FADE_MILLIS), contentKey = { it.key }) { shown ->
            val isLeaving = shown != current
            Screen(isLeaving) {
                when (shown.phase) {
                    Phase.SPLASH -> SplashScreen(isSlow = state.isSlow)

                    Phase.STORE_ERROR ->
                        StoreErrorScreen(
                            isWorking = state.isWorking,
                            signOutFailed = state.signOutFailed,
                            clearFailed = state.clearFailed,
                            isLeaving = isLeaving,
                            onReadAgain = onReadAgain,
                            onSignOut = onSignOut,
                            onClearAppData = onClearAppData
                        )

                    // Stage 1 puts the screen here.
                    Phase.SIGNED_OUT -> Placeholder(stringResource(R.string.app_signed_out))

                    Phase.SIGNED_IN ->
                        sessions.SaveableStateProvider(shown.sessionId.orEmpty()) {
                            SessionScope(shown.sessionId.orEmpty(), signedIn)
                        }
                }
            }
        }
    }
}

/**
 * What the screens of a session have saved. It stays until it is known that the session has ended, for a new process
 * has to read the session first. That can have ended before the process began, so what comes back is looked at too.
 */
@Composable
private fun rememberSessionStates(current: Shown): SaveableStateHolder {
    val states = rememberSaveableStateHolder()
    if (current.phase == Phase.SIGNED_IN || current.phase == Phase.SIGNED_OUT) {
        SideEffect {
            (states.keys - current.sessionId).filterNotNull().forEach { ended ->
                states.removeState(ended)
                // While its screens are still fading out, the first time only stops them from being saved again. What
                // was saved the last time the app went to the background goes with the second.
                states.removeState(ended)
            }
        }
    }
    return states
}

/**
 * One that [isLeaving] can still be seen, and that is all: no finger, key or screen reader gets through to it. What it
 * shows in a window of its own, such as a dialog, it has to take away itself. It gives up the focus too, for whatever
 * key goes to a screen is lost there.
 */
@Composable
private fun Screen(isLeaving: Boolean, content: @Composable () -> Unit) {
    // Read as each event comes: a finger that is down when the fade begins has to be let go of too.
    val ignoresInput by rememberUpdatedState(isLeaving)
    val focusManager = LocalFocusManager.current
    var hasFocus by remember { mutableStateOf(false) }
    if (isLeaving && hasFocus) {
        SideEffect { focusManager.clearFocus(force = true) }
    }
    Box(
        Modifier
            .fillMaxSize()
            .onFocusChanged { hasFocus = it.hasFocus }
            .focusProperties { onEnter = { if (ignoresInput) cancelFocusChange() } }
            .focusGroup()
            .pointerInput(Unit) {
                awaitPointerEventScope {
                    while (true) {
                        val event = awaitPointerEvent(PointerEventPass.Initial)
                        if (ignoresInput) event.changes.forEach { it.consume() }
                    }
                }
            }
            .onPreviewKeyEvent { ignoresInput }
            .then(if (isLeaving) Modifier.clearAndSetSemantics {} else Modifier)
    ) {
        content()
    }
}

@Composable
private fun Placeholder(text: String) {
    Box(Modifier.fillMaxSize().safeDrawingPadding(), contentAlignment = Alignment.Center) {
        Text(text, style = NorviqTheme.typography.title3)
    }
}
