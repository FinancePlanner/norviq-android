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
 * has up to Android 10, may cover the app meanwhile, until another screen of the app comes to the front.
 *
 * The library does not say which question a result is for. It gives it to whoever asked last, on a new screen too if
 * the old one was made anew. So there are two things here: the [Question] somebody waits for, and the [Prompt] the
 * library has still to report, one for each screen. While somebody waits nobody else is asked, and while a prompt is
 * not reported nobody is asked on its screen.
 *
 * With one exception, or a library that never reports would end it for good: [MAX_SILENCE] after the next question
 * was asked, a prompt that is not a PIN screen is given up. If its result comes after all, on the same screen, it is
 * taken for that of the question which is there by then.
 *
 * All of it happens on the main thread, whoever asks.
 */
@Singleton
internal class BiometricDeviceAuthenticator @Inject constructor(
    @param:ApplicationContext private val context: Context,
    private val dispatchers: DispatcherProvider
) : DeviceAuthenticator {
    private class Screen(val activity: ComponentActivity, val launcher: AuthenticationResultLauncher) {
        val store = activity.viewModelStore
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

    /** What the library has still to report, by its [Prompt.store]. */
    private val prompts = mutableMapOf<ViewModelStore, Prompt>()

    private val screenToAskOn get() = screens.lastOrNull { it.isInSight }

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
        val last = prompts[screenToAskOn?.store] ?: return true
        val isOver = withTimeoutOrNull(MAX_SILENCE) { last.isOver.await() } != null
        if (!isOver && !last.hasPinScreen) forget(last)
        return isOver
    }

    private suspend fun CoroutineScope.ask(mine: Question, title: String): DeviceAuthResult {
        // Out of sight, the library would keep the question and ask it when the app is back. And it can be another
        // screen by now than the one that was waited for.
        val screen = screenToAskOn?.takeIf { it.store !in prompts } ?: return DeviceAuthResult.FAILED
        val shown = Prompt(screen.store)
        mine.screen = screen
        mine.prompt = shown
        prompts[screen.store] = shown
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
        if (prompts[over.store] === over) prompts -= over.store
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
                // The PIN screen lies under this one now, and so does the screen that would hear of a return.
                question?.takeIf { it.screen !== screen && it.prompt?.isCovered == true }
                    ?.let { end(it, DeviceAuthResult.FAILED) }
            }

            Lifecycle.Event.ON_PAUSE -> shown?.isCovered = shown.hasPinScreen

            Lifecycle.Event.ON_STOP -> when (shown?.hasPinScreen) {
                // It can have opened while the app was paused already.
                true -> shown.isCovered = true

                false -> end(asked, DeviceAuthResult.FAILED)

                null -> Unit
            }

            Lifecycle.Event.ON_DESTROY -> {
                screens -= screen
                if (asked != null) end(asked, DeviceAuthResult.FAILED)
                // If it is made anew, the library goes on there. Otherwise nobody is left to report to.
                if (!screen.activity.isChangingConfigurations) prompts[screen.store]?.let(::forget)
            }

            else -> Unit
        }
    }

    /**
     * [activity] opens a screen, which gives back a result unless the [requestCode] is below 0. One that does, while
     * the library has a prompt there, is the phone's own screen for the PIN: the library opens it up to Android 10, and
     * nothing else of the app does meanwhile. The question can be over by then, just before.
     */
    @MainThread
    fun onScreenOpened(activity: ComponentActivity, requestCode: Int) {
        if (requestCode < 0) return
        prompts[activity.viewModelStore]?.hasPinScreen = true
    }

    /** What the library reports to [activity]: how its last prompt ended, whether or not somebody waits for that. */
    @MainThread
    fun onResult(activity: ComponentActivity, result: AuthenticationResult) {
        val over = prompts[activity.viewModelStore] ?: return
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
