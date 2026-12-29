package org.norviq.app

import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import java.io.IOException
import java.util.Optional
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import org.norviq.app.start.DebugSignIn
import org.norviq.core.common.AppEnvironment
import org.norviq.core.common.AppLanguage
import org.norviq.core.common.Appearance
import org.norviq.core.common.BuildType
import org.norviq.core.datastore.SettingsRepository

/** What debug and beta builds have to test with. */
@HiltViewModel
internal class DebugViewModel @Inject constructor(
    @BuildType buildType: String,
    private val settings: SettingsRepository,
    signIn: Optional<DebugSignIn>
) : ViewModel() {
    private val debugSignIn = signIn.orElse(null).takeIf { buildType == "debug" }
    private var signingIn: Job? = null

    /** The text of the button that signs in without an account, if there is one. */
    val signInTitle: Int? = debugSignIn?.title

    val hasMenu = buildType == "debug" || buildType == "beta"

    /** Those that this build can be in. */
    val environments = AppEnvironment.entries.filter { AppEnvironment.resolve(buildType, it.name) == it }

    fun signIn() {
        if (debugSignIn == null || signingIn?.isActive == true) return
        signingIn = viewModelScope.launch { signIn(debugSignIn) }
    }

    /** What fails here is the Keystore or the disk, in any way they like. Only the class goes to the log. */
    @Suppress("TooGenericExceptionCaught")
    private suspend fun signIn(debugSignIn: DebugSignIn) {
        try {
            debugSignIn.signIn()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w("Session", "Not signed in: ${e.javaClass.name}")
        }
    }

    fun setLanguage(language: AppLanguage) = save { settings.setLanguage(language) }

    fun setAppearance(appearance: Appearance) = save { settings.setAppearance(appearance) }

    /** If the disk is full, the menu goes on showing the old choice. */
    private fun save(choice: suspend () -> Unit) {
        viewModelScope.launch {
            try {
                choice()
            } catch (e: IOException) {
                Log.w("Settings", "Not saved: ${e.javaClass.name}")
            }
        }
    }
}
