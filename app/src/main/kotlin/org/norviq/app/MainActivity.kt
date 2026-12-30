package org.norviq.app

import android.content.Context
import android.content.Intent
import android.content.res.Configuration
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.viewModels
import androidx.biometric.registerForAuthenticationResult
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.withFrameNanos
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.AndroidEntryPoint
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.components.SingletonComponent
import java.util.Locale
import javax.inject.Inject
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import org.norviq.app.oauth.CustomTabsOAuthBrowser
import org.norviq.app.security.BiometricDeviceAuthenticator
import org.norviq.app.start.AppStart
import org.norviq.app.ui.DebugActions
import org.norviq.app.ui.NorviqApp
import org.norviq.app.ui.PageBehindSystemBars
import org.norviq.app.ui.SignedInScreen
import org.norviq.app.ui.SignedOutScreen
import org.norviq.core.common.AppEnvironment
import org.norviq.core.common.AppLanguage
import org.norviq.core.datastore.SettingsRepository
import org.norviq.core.designsystem.theme.NorviqTheme

@AndroidEntryPoint
class MainActivity : ComponentActivity() {
    @Inject internal lateinit var start: AppStart

    @Inject internal lateinit var deviceAuthenticator: BiometricDeviceAuthenticator

    @Inject internal lateinit var oauthBrowser: CustomTabsOAuthBrowser
    private val viewModel: MainViewModel by viewModels()
    private val debug: DebugViewModel by viewModels()

    /** The library wants it made with the activity, and there may be no second one: only the last is told anything. */
    private val devicePrompt = registerForAuthenticationResult { deviceAuthenticator.onResult(this, it) }

    /** The one this activity was made in. */
    private lateinit var language: AppLanguage

    /** Android asks for the language before Hilt has filled the fields. */
    @EntryPoint
    @InstallIn(SingletonComponent::class)
    internal interface BeforeInjection {
        fun settings(): SettingsRepository
    }

    /**
     * Shows everything in the app's language, whatever the phone speaks: strings, dialogs and sheets take it from the
     * activity. Only the language is set, so the rest of the configuration still follows the phone.
     */
    override fun attachBaseContext(newBase: Context) {
        super.attachBaseContext(newBase)
        val settings = EntryPointAccessors.fromApplication<BeforeInjection>(newBase).settings()
        settings.refreshLanguage()
        language = settings.settings.value.language
        applyOverrideConfiguration(Configuration().apply { setLocale(Locale.forLanguageTag(language.tag)) })
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        deviceAuthenticator.attach(this, devicePrompt)
        oauthBrowser.attach(this)
        setContent {
            val state by viewModel.state.collectAsStateWithLifecycle()
            NorviqTheme(state.appearance) {
                PageBehindSystemBars()
                NorviqApp(
                    state = state,
                    onReadAgain = viewModel::readAgain,
                    onSignOut = viewModel::signOut,
                    onClearAppData = viewModel::clearAppData,
                    signedOut = { isLeaving ->
                        SignedOutScreen(
                            isLeaving = isLeaving,
                            environment = debug.environmentToShow(state),
                            environmentFailed = state.environmentFailed,
                            signInTitle = debug.signInTitle,
                            onSignIn = debug::signIn
                        )
                    },
                    signedIn = { isLeaving ->
                        SignedInScreen(
                            state = state,
                            isLeaving = isLeaving,
                            debug = debug.actions(viewModel, state.sessionId),
                            onDismissSignOutFailure = viewModel::onDismissSignOutFailure
                        )
                    }
                )
            }
            LaunchedEffect(Unit) {
                // The first of these is the frame that is being drawn now.
                repeat(2) { withFrameNanos { } }
                start.onFirstFrame()
            }
        }
        // From Android 13 the choice is Android's own, and it starts the activity again by itself.
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) {
            lifecycleScope.launch {
                viewModel.state.first { it.language != language }
                recreate()
            }
        }
    }

    /** The library opens the phone's screen for the PIN with this, up to Android 10. Nothing else tells of it. */
    @Deprecated("Android wants a result contract instead. The library has one, and it leads here.")
    override fun startActivityForResult(intent: Intent, requestCode: Int, options: Bundle?) {
        deviceAuthenticator.onScreenOpened(this, requestCode)
        @Suppress("DEPRECATION")
        super.startActivityForResult(intent, requestCode, options)
    }
}

/** For the menu that the session [sessionId] is shown. Null where there is no menu. */
internal fun DebugViewModel.actions(main: MainViewModel, sessionId: String?): DebugActions? = if (!hasMenu) {
    null
} else {
    DebugActions(
        environments = environments,
        onEnvironment = { main.changeEnvironment(it, sessionId) },
        onLanguage = ::setLanguage,
        onAppearance = ::setAppearance,
        onSignOut = { main.signOut(sessionId) }
    )
}

/** On the signed-out screen, where the menu is out of reach. Null in a release. */
internal fun DebugViewModel.environmentToShow(state: MainUiState): AppEnvironment? =
    state.environment.takeIf { hasMenu }
