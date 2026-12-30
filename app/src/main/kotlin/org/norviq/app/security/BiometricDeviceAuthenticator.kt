package org.norviq.app.security

import android.app.KeyguardManager
import android.content.Context
import android.util.Log
import androidx.activity.ComponentActivity
import androidx.annotation.MainThread
import androidx.biometric.AuthenticationRequest.Biometric
import androidx.biometric.AuthenticationRequest.Companion.biometricRequest
import androidx.biometric.AuthenticationResult
import androidx.biometric.AuthenticationResultLauncher
import androidx.biometric.BiometricPrompt
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.ViewModelStore
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import org.norviq.core.common.DispatcherProvider
import org.norviq.core.data.security.DeviceAuthResult
import org.norviq.core.data.security.DeviceAuthenticator
import org.norviq.core.data.security.DeviceAuthenticator.Availability

/** Nobody waits longer than this for a prompt that has gone to be reported as over. Normally it is at once. */
internal val MAX_SILENCE = 2.seconds

/**
 * Asks with `androidx.biometric`, on the screen of the app that was used last.
 *
 * A question ends with the first of these: the user answers, the app is left, its screen goes (also when the phone is
 * turned or the language changes), or whoever asked stops waiting. Only the phone's own screen for the PIN, which it
 * has up to Android 10, may cover the app meanwhile.
 *
 * The library does not say which question a result is for. It gives it to whoever asked last, on a new screen too if
 * the old one was made anew. So there are two things here: the [Question] somebody waits for, and the [Prompt] the
 * library has still to report. As long as there is one of either, nothing else is asked.
 *
 * All of it happens on the main thread, whoever asks.
 */
@Singleton
internal class BiometricDeviceAuthenticator @Inject constructor(
    @param:ApplicationContext private val context: Context,
    private val dispatchers: DispatcherProvider
) : DeviceAuthenticator {
    private class Screen(val activity: ComponentActivity, val launcher: AuthenticationResultLauncher) {
        val isInSight get() = activity.lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)
    }

    private class Question {
        val answer = CompletableDeferred<DeviceAuthResult>()
        var screen: Screen? = null
        var prompt: Prompt? = null
    }

    /** [store] is what the library keeps when a screen is made anew, and so tells whose prompt it is. */
    private class Prompt(val store: ViewModelStore) {
        val isOver = CompletableDeferred<Unit>()
        var hasPinScreen = false
        var isCovered = false

        /** The app is in sight again after the PIN screen. The answer comes just before that, if there is one. */
        val isBack = CompletableDeferred<Unit>()
    }

    /** The one that was used last is the last. */
    private val screens = mutableListOf<Screen>()
    private var question: Question? = null
    private var prompt: Prompt? = null

    /** A phone with a screen lock can always be asked for that, whether or not it knows a finger or a face. */
    override fun availability(): Availability {
        val keyguard = checkNotNull(context.getSystemService(KeyguardManager::class.java))
        return if (keyguard.isDeviceSecure) Availability.AVAILABLE else Availability.NO_CREDENTIAL
    }

    override suspend fun authenticate(title: String): DeviceAuthResult = withContext(dispatchers.main) {
        if (question != null) return@withContext DeviceAuthResult.FAILED
        val mine = Question()
        question = mine
        try {
            when {
                !isLastPromptOver() -> DeviceAuthResult.FAILED
                screens.isEmpty() -> DeviceAuthResult.UNAVAILABLE
                else -> ask(mine, title)
            }
        } finally {
            end(mine, DeviceAuthResult.FAILED)
            question = null
        }
    }

    /**
     * After [MAX_SILENCE] a prompt that was taken away is given up, for the next question. A PIN screen is not: it
     * cannot be taken away, and may be open somewhere still and answer at any time.
     */
    private suspend fun isLastPromptOver(): Boolean {
        val last = prompt ?: return true
        val isOver = withTimeoutOrNull(MAX_SILENCE) { last.isOver.await() } != null
        if (!isOver && !last.hasPinScreen) forget(last)
        return isOver
    }

    private suspend fun CoroutineScope.ask(mine: Question, title: String): DeviceAuthResult {
        // Out of sight, the library would keep the question and ask it when the app is back.
        val screen = screens.lastOrNull { it.isInSight } ?: return DeviceAuthResult.FAILED
        val shown = Prompt(screen.activity.viewModelStore)
        mine.screen = screen
        mine.prompt = shown
        prompt = shown
        val request = biometricRequest(title, Biometric.Fallback.DeviceCredential) {
            setMinStrength(Biometric.Strength.Class2)
        }
        if (!isDone { screen.launcher.launch(request) }) {
            end(mine, DeviceAuthResult.UNAVAILABLE)
            forget(shown)
        }
        val returned = launch {
            shown.isBack.await()
            delay(MAX_SILENCE)
            end(mine, DeviceAuthResult.FAILED)
        }
        return try {
            mine.answer.await()
        } finally {
            returned.cancel()
        }
    }

    /** Takes the prompt away too, at once: after the end of its screen the library would leave it there. */
    private fun end(asked: Question, result: DeviceAuthResult) {
        if (asked.answer.complete(result)) asked.screen?.let { isDone { it.launcher.cancel() } }
    }

    private fun forget(over: Prompt) {
        if (prompt === over) prompt = null
        over.isOver.complete(Unit)
    }

    /** The library may fail in ways of its own. The message can be a text of the system, and is not for the log. */
    @Suppress("TooGenericExceptionCaught")
    private fun isDone(step: () -> Unit): Boolean = try {
        step()
        true
    } catch (e: Exception) {
        Log.w("AppLock", "Phone's unlock failed: ${e.javaClass.name}")
        false
    }

    /** [activity] can be asked on from now on, until it ends. */
    @MainThread
    fun attach(activity: ComponentActivity, launcher: AuthenticationResultLauncher) {
        val screen = Screen(activity, launcher)
        screens += screen
        activity.lifecycle.addObserver(LifecycleEventObserver { _, event -> follow(screen, event) })
    }

    private fun follow(screen: Screen, event: Lifecycle.Event) {
        val asked = question?.takeIf { it.screen === screen }
        val shown = asked?.prompt
        when (event) {
            Lifecycle.Event.ON_RESUME -> {
                screens -= screen
                screens += screen
                if (shown?.isCovered == true) shown.isBack.complete(Unit)
            }

            Lifecycle.Event.ON_PAUSE -> shown?.isCovered = shown.hasPinScreen

            Lifecycle.Event.ON_STOP -> if (shown?.hasPinScreen == false) end(asked, DeviceAuthResult.FAILED)

            Lifecycle.Event.ON_DESTROY -> {
                screens -= screen
                if (asked != null) end(asked, DeviceAuthResult.FAILED)
                // If it is made anew, the library goes on there. Otherwise nobody is left to report to.
                val last = prompt?.takeIf { it.store === screen.activity.viewModelStore }
                if (last != null && !screen.activity.isChangingConfigurations) forget(last)
            }

            else -> Unit
        }
    }

    /**
     * [activity] opens a screen, which gives back a result unless the [requestCode] is below 0. One that does, while
     * it is asked on, is the phone's own screen for the PIN: the library opens it up to Android 10, and nothing else
     * of the app does meanwhile.
     */
    @MainThread
    fun onScreenOpened(activity: ComponentActivity, requestCode: Int) {
        if (requestCode < 0) return
        question?.takeIf { it.screen?.activity === activity }?.prompt?.hasPinScreen = true
    }

    /** What the library reports to [activity]: how its last prompt ended, whether or not somebody waits for that. */
    @MainThread
    fun onResult(activity: ComponentActivity, result: AuthenticationResult) {
        val over = prompt?.takeIf { it.store === activity.viewModelStore } ?: return
        forget(over)
        question?.takeIf { it.prompt === over }?.answer?.complete(result.toDeviceAuthResult())
    }
}

/** Only a success is a yes. Its text is the system's own, and goes nowhere. */
internal fun AuthenticationResult.toDeviceAuthResult(): DeviceAuthResult = when (this) {
    is AuthenticationResult.Success -> DeviceAuthResult.AUTHENTICATED

    is AuthenticationResult.Error -> when (errorCode) {
        BiometricPrompt.ERROR_USER_CANCELED,
        BiometricPrompt.ERROR_NEGATIVE_BUTTON,
        BiometricPrompt.ERROR_CANCELED,
        BiometricPrompt.ERROR_TIMEOUT,
        BiometricPrompt.ERROR_LOCKOUT,
        BiometricPrompt.ERROR_LOCKOUT_PERMANENT -> DeviceAuthResult.FAILED

        else -> DeviceAuthResult.UNAVAILABLE
    }

    // There is no button of our own on the prompt.
    is AuthenticationResult.CustomFallbackSelected -> DeviceAuthResult.UNAVAILABLE
}
