package org.norviq.app.probe

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.viewModels
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.createSavedStateHandle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.viewmodel.compose.viewModel
import dagger.hilt.android.AndroidEntryPoint
import javax.inject.Inject
import kotlinx.coroutines.launch
import org.norviq.app.MainViewModel
import org.norviq.app.R
import org.norviq.app.ui.NorviqApp
import org.norviq.app.ui.TabShell
import org.norviq.core.common.AppEnvironment
import org.norviq.core.designsystem.theme.NorviqTheme
import org.norviq.core.navigation.AppDestination
import org.norviq.core.network.SessionTokens
import org.norviq.core.network.TokenStore

/**
 * The app as `MainActivity` shows it, with the real session store, but with a screen that counts behind every row of a
 * hub. For `ProcessDeathTest`, and only in debug builds.
 */
@AndroidEntryPoint
class SavedStateActivity : ComponentActivity() {
    @Inject internal lateinit var store: TokenStore
    private val viewModel: MainViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            val state by viewModel.state.collectAsStateWithLifecycle()
            NorviqTheme(state.appearance) {
                Column(Modifier.safeDrawingPadding()) {
                    Row {
                        // A real sign-in has a new ID every time. These come back, to show what was left of the last.
                        listOf("Session A", "Session B").forEach { id ->
                            CommandButton(id) { lifecycleScope.launch { store.write(session(id)) } }
                        }
                        CommandButton(stringResource(R.string.app_probe_end_session)) {
                            lifecycleScope.launch { store.clear() }
                        }
                    }
                    NorviqApp(
                        state = state,
                        onReadAgain = viewModel::readAgain,
                        onSignOut = viewModel::signOut,
                        onClearAppData = viewModel::clearAppData,
                        signedIn = { TabShell("0", onOpenDebugMenu = null) { destination, _ -> Counters(destination) } }
                    )
                }
            }
        }
    }

    private fun session(id: String) = SessionTokens("made-up", "made-up", null, id, AppEnvironment.LOCAL)
}

private class CountingViewModel(private val saved: SavedStateHandle) : ViewModel() {
    val count = saved.getStateFlow(COUNT, 0)

    fun add() {
        saved[COUNT] = count.value + 1
    }

    private companion object {
        const val COUNT = "count"
    }
}

@Composable
private fun CommandButton(text: String, onClick: () -> Unit) {
    TextButton(onClick) { Text(text) }
}

@Composable
private fun Counters(
    destination: AppDestination,
    viewModel: CountingViewModel = viewModel { CountingViewModel(createSavedStateHandle()) }
) {
    var onScreen by rememberSaveable { mutableIntStateOf(0) }
    val inViewModel by viewModel.count.collectAsStateWithLifecycle()
    Column {
        CommandButton(stringResource(R.string.app_probe_on_screen, destination.name, onScreen)) { onScreen++ }
        CommandButton(stringResource(R.string.app_probe_in_view_model, destination.name, inViewModel), viewModel::add)
    }
}
