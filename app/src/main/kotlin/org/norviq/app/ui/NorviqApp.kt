package org.norviq.app.ui

import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.updateTransition
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.SaveableStateHolder
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.lifecycle.viewmodel.ViewModelStoreProvider
import androidx.lifecycle.viewmodel.compose.LocalViewModelStoreOwner
import java.util.UUID
import org.norviq.app.MainUiState
import org.norviq.app.Phase
import org.norviq.core.designsystem.theme.NorviqTheme

/** As on iOS, where the splash fades into what comes next. */
private const val FADE_MILLIS = 400

/** As many can be on the screen at once: signed in and out again before the first has faded out. */
private const val OWNERS_KEPT = 3

/**
 * What is on the screen, and whose it is: the id of a session, or of a visit to the signed-out screens. The next one is
 * another screen, even if nothing was shown between the two.
 */
private data class Shown(val phase: Phase, val owner: String) {
    /** What screens save is found again by this, also in the next process. There an enum has another hash. */
    val key: String get() = "${phase.name} $owner"
}

/** The screens of [signedIn] are told when they are on their way out, to take away any window of their own. */
@Composable
internal fun NorviqApp(
    state: MainUiState,
    onReadAgain: () -> Unit,
    onSignOut: () -> Unit,
    onClearAppData: () -> Unit,
    modifier: Modifier = Modifier,
    signedOut: @Composable () -> Unit = { SignedOutScreen() },
    signedIn: @Composable (isLeaving: Boolean) -> Unit
) {
    val visit = rememberVisit(state.phase)
    val current = Shown(state.phase, if (state.phase == Phase.SIGNED_OUT) visit else state.sessionId.orEmpty())
    Surface(modifier.fillMaxSize(), color = NorviqTheme.colors.page) {
        val states = rememberScreenStates(current)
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

                    Phase.SIGNED_OUT ->
                        states.SaveableStateProvider(shown.owner) { SessionScope(shown.owner) { signedOut() } }

                    Phase.SIGNED_IN ->
                        states.SaveableStateProvider(shown.owner) { SessionScope(shown.owner) { signedIn(isLeaving) } }
                }
            }
        }
    }
}

/**
 * An id for this visit to the signed-out screens, which a new activity and a new process find again. There is another
 * one as soon as somebody is signed in, even if only the next activity sees it.
 */
@Composable
private fun rememberVisit(phase: Phase): String =
    rememberSaveable(phase == Phase.SIGNED_IN) { UUID.randomUUID().toString() }

/**
 * What the screens of a session have saved, and those of a visit to the signed-out screens. It stays until it is known
 * that the session or the visit has ended, for a new process has to read the session first. That can have ended before
 * the process began, so what comes back is looked at too.
 *
 * Their view models go with them. [SessionScope] sees to that, but not while the activity is made anew. What it has
 * left is found by the ids of the last owners.
 */
@Composable
private fun rememberScreenStates(current: Shown): SaveableStateHolder {
    val states = rememberSaveableStateHolder()
    val activity = checkNotNull(LocalViewModelStoreOwner.current)
    var owners by rememberSaveable { mutableStateOf(emptyList<String>()) }
    if (current.phase == Phase.SIGNED_IN || current.phase == Phase.SIGNED_OUT) {
        SideEffect {
            (states.keys - current.owner).forEach { ended ->
                states.removeState(ended)
                // While its screens are still fading out, the first time only stops them from being saved again. What
                // was saved the last time the app went to the background goes with the second.
                states.removeState(ended)
            }
            if (current.owner !in owners) owners = (owners + current.owner).takeLast(OWNERS_KEPT)
            // Does nothing to one that is still fading out.
            (owners - current.owner).forEach { ViewModelStoreProvider(activity, it).clearAllKeys() }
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
