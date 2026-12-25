package org.norviq.app.ui

import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import org.norviq.app.MainUiState
import org.norviq.app.Phase
import org.norviq.app.R
import org.norviq.core.designsystem.theme.NorviqTheme

/** As on iOS, where the splash fades into what comes next. */
private const val FADE_MILLIS = 400

@Composable
internal fun NorviqApp(
    state: MainUiState,
    onReadAgain: () -> Unit,
    onSignOut: () -> Unit,
    onClearAppData: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(modifier.fillMaxSize(), color = NorviqTheme.colors.page) {
        Crossfade(state.phase, animationSpec = tween(FADE_MILLIS), label = "phase") { phase ->
            when (phase) {
                Phase.SPLASH -> SplashScreen(isSlow = state.isSlow)

                Phase.STORE_ERROR ->
                    StoreErrorScreen(
                        isWorking = state.isWorking,
                        signOutFailed = state.signOutFailed,
                        onReadAgain = onReadAgain,
                        onSignOut = onSignOut,
                        onClearAppData = onClearAppData
                    )

                // Task 12 and Stage 1 put the screens here.
                Phase.SIGNED_OUT -> Placeholder(stringResource(R.string.app_signed_out))

                Phase.SIGNED_IN -> Placeholder(stringResource(R.string.app_signed_in))
            }
        }
    }
}

@Composable
private fun Placeholder(text: String) {
    Box(Modifier.fillMaxSize().safeDrawingPadding(), contentAlignment = Alignment.Center) {
        Text(text, style = NorviqTheme.typography.title3)
    }
}
