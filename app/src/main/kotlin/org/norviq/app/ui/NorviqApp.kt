package org.norviq.app.ui

import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import org.norviq.app.MainUiState
import org.norviq.app.Phase
import org.norviq.app.R
import org.norviq.core.designsystem.theme.NorviqTheme

/** As on iOS, where the splash fades into what comes next. */
private const val FADE_MILLIS = 400

/** What is on the screen. The next session is another screen, even if nothing was shown between the two. */
private data class Shown(val phase: Phase, val sessionId: String?)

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
        Crossfade(current, animationSpec = tween(FADE_MILLIS), label = "phase") { shown ->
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

                    Phase.SIGNED_IN -> SessionScope(shown.sessionId.orEmpty(), signedIn)
                }
            }
        }
    }
}

/**
 * One that [isLeaving] can still be seen, and that is all: no finger, key or screen reader gets through to it. What it
 * shows in a window of its own, such as a dialog, it has to take away itself.
 */
@Composable
private fun Screen(isLeaving: Boolean, content: @Composable () -> Unit) {
    // Read as each event comes: a finger that is down when the fade begins has to be let go of too.
    val ignoresInput by rememberUpdatedState(isLeaving)
    Box(
        Modifier
            .fillMaxSize()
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
