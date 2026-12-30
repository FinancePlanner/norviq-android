package org.norviq.app

import android.content.Context
import android.content.Intent
import android.view.WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS
import androidx.activity.compose.setContent
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.test.junit4.v2.createEmptyComposeRule
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.test.core.app.ActivityScenario
import dagger.hilt.android.EntryPointAccessors
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNotSame
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.norviq.app.di.DebugGraph
import org.norviq.app.ui.SessionScope
import org.norviq.core.common.Appearance
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(application = NorviqApplication::class)
class MainActivityTest {
    @get:Rule
    val compose = createEmptyComposeRule()
    private val app: Context = RuntimeEnvironment.getApplication()

    @Before
    fun awaitStart() = awaitStartOf(app)

    /** The view models of a session come from Hilt too, although another owner than the activity keeps them. */
    @Test
    fun hiltMakesTheViewModelsOfASession() {
        ActivityScenario.launch<MainActivity>(Intent(app, MainActivity::class.java)).use { scenario ->
            var ofTheSession: MainViewModel? = null
            lateinit var ofTheActivity: MainViewModel
            scenario.onActivity {
                ofTheActivity = ViewModelProvider(it)[MainViewModel::class.java]
                it.setContent {
                    SessionScope("session-1") {
                        val made = viewModel<MainViewModel>()
                        SideEffect { ofTheSession = made }
                    }
                }
            }
            compose.waitForIdle()

            assertNotNull(ofTheSession)
            assertNotSame(ofTheActivity, ofTheSession)
        }
    }

    /** From Android 15 the page is drawn behind the system bars, so the theme of the phone alone is not enough. */
    @Test
    fun theStatusBarCanBeReadInTheThemeOfTheApp() {
        val settings = EntryPointAccessors.fromApplication<DebugGraph>(app).settings()
        ActivityScenario.launch<MainActivity>(Intent(app, MainActivity::class.java)).use { scenario ->
            listOf(Appearance.DARK, Appearance.LIGHT, Appearance.DARK).forEach { appearance ->
                runBlocking { settings.setAppearance(appearance) }
                compose.waitUntil(timeoutMillis = 10_000) {
                    var hasDarkIcons = false
                    scenario.onActivity {
                        val shown = checkNotNull(it.window.insetsController).systemBarsAppearance
                        hasDarkIcons = shown and APPEARANCE_LIGHT_STATUS_BARS != 0
                    }
                    hasDarkIcons == (appearance == Appearance.LIGHT)
                }
            }
        }
    }
}
