package org.norviq.app.security

import android.app.Activity
import android.app.KeyguardManager
import android.content.Intent
import android.content.pm.PackageManager
import android.hardware.biometrics.BiometricPrompt
import android.os.Looper
import androidx.lifecycle.Lifecycle
import androidx.test.core.app.ActivityScenario
import dagger.hilt.android.EntryPointAccessors
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotSame
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.norviq.app.MainActivity
import org.norviq.app.NorviqApplication
import org.norviq.app.awaitStartOf
import org.norviq.app.di.DebugDataGraph
import org.norviq.core.data.security.DeviceAuthResult
import org.norviq.core.data.security.DeviceAuthResult.AUTHENTICATED
import org.norviq.core.data.security.DeviceAuthResult.FAILED
import org.norviq.core.data.security.DeviceAuthResult.UNAVAILABLE
import org.norviq.core.data.security.DeviceAuthenticator.Availability
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowActivity
import org.robolectric.shadows.ShadowBiometricPrompt

/** The app as it is, with the library as it is. Only the prompt of Android is played, that of Android 11 and later. */
@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(application = NorviqApplication::class)
class DevicePromptTest {
    private val app = RuntimeEnvironment.getApplication()
    private val device get() = EntryPointAccessors.fromApplication<DebugDataGraph>(app).deviceAuthenticator()

    @Before
    fun awaitStart() {
        awaitStartOf(app)
        shadowOf(app.getSystemService(KeyguardManager::class.java)).setIsDeviceSecure(true)
        ShadowBiometricPrompt.reset()
    }

    private fun settle() = shadowOf(Looper.getMainLooper()).idle()

    private fun ask(title: String = "Unlock Norviq"): Deferred<DeviceAuthResult> =
        CoroutineScope(Dispatchers.Main).async { device.authenticate(title) }.also { settle() }

    private fun launchApp() =
        ActivityScenario.launch<MainActivity>(Intent(app, MainActivity::class.java)).also { settle() }

    private fun assertEnds(expected: DeviceAuthResult, asked: Deferred<DeviceAuthResult>) {
        settle()
        assertTrue("Still waits", asked.isCompleted)
        assertEquals(expected, asked.getCompleted())
    }

    private fun shownPrompt(): BiometricPrompt = checkNotNull(ShadowBiometricPrompt.getCurrentPrompt())

    @Test
    fun theUserIsAskedAndTheAnswerArrives() = launchApp().use {
        assertEquals(Availability.AVAILABLE, device.availability())
        val asked = ask()
        assertEquals("Unlock Norviq", shownPrompt().title)
        assertEquals("Finger, face or screen lock", 0x80ff, shownPrompt().allowedAuthenticators)
        ShadowBiometricPrompt.failCurrentSessionOnce()
        settle()
        assertFalse("One wrong finger is no answer", asked.isCompleted)

        ShadowBiometricPrompt.authenticateCurrentSessionSuccessfully()

        assertEnds(AUTHENTICATED, asked)
    }

    @Test
    fun aCancelArrivesAndTheUserCanBeAskedAgain() = launchApp().use {
        val asked = ask()
        ShadowBiometricPrompt.authenticateCurrentSessionWithError(
            BiometricPrompt.BIOMETRIC_ERROR_USER_CANCELED,
            "text of the system"
        )
        assertEnds(FAILED, asked)

        val again = ask()
        ShadowBiometricPrompt.authenticateCurrentSessionSuccessfully()
        assertEnds(AUTHENTICATED, again)
    }

    /** The library refuses it. That is no reason to fail, nor to keep the next question waiting. */
    @Test
    fun withoutATitleNobodyIsAsked() = launchApp().use {
        assertEnds(UNAVAILABLE, ask(title = ""))

        val next = ask()
        ShadowBiometricPrompt.authenticateCurrentSessionSuccessfully()
        assertEnds(AUTHENTICATED, next)
    }

    @Test
    fun aTurnedPhoneEndsTheQuestionAndTheNewScreenCanAsk() = launchApp().use { scenario ->
        val asked = ask()
        val first = shownPrompt()

        scenario.recreate()

        assertEnds(FAILED, asked)
        val next = ask()
        assertFalse(next.isCompleted)
        assertNotSame(first, shownPrompt())
        ShadowBiometricPrompt.authenticateCurrentSessionSuccessfully()
        assertEnds(AUTHENTICATED, next)
    }

    @Test
    fun leavingTheAppEndsTheQuestion() = launchApp().use { scenario ->
        val asked = ask()

        scenario.moveToState(Lifecycle.State.CREATED)

        assertEnds(FAILED, asked)
        scenario.moveToState(Lifecycle.State.RESUMED)
        val next = ask()
        ShadowBiometricPrompt.authenticateCurrentSessionSuccessfully()
        assertEnds(AUTHENTICATED, next)
    }

    /**
     * Up to Android 10 the PIN has a screen of its own, opened by the library. This Android is newer, but on a watch
     * the library still goes that way.
     */
    private fun askWithPinScreen(): Deferred<DeviceAuthResult> {
        shadowOf(app.packageManager).setSystemFeature(PackageManager.FEATURE_WATCH, true)
        return ask()
    }

    @Test
    fun thePinScreenCoversTheAppAndItsAnswerArrives() = launchApp().use { scenario ->
        mapOf(Activity.RESULT_OK to AUTHENTICATED, Activity.RESULT_CANCELED to FAILED).forEach { (code, expected) ->
            val asked = askWithPinScreen()
            lateinit var pinScreen: ShadowActivity.IntentForResult
            scenario.onActivity { pinScreen = checkNotNull(shadowOf(it).nextStartedActivityForResult) }
            scenario.moveToState(Lifecycle.State.CREATED)
            settle()
            assertFalse(asked.isCompleted)

            scenario.moveToState(Lifecycle.State.STARTED)
            scenario.onActivity { shadowOf(it).receiveResult(pinScreen.intent, code, null) }

            assertEnds(expected, asked)
            scenario.moveToState(Lifecycle.State.RESUMED)
        }
    }

    /** The user has turned the phone while typing. The old question is over, and its yes is none for the next. */
    @Test
    fun aYesFromThePinScreenOfAnEarlierScreenIsNotOneForTheNextQuestion() = launchApp().use { scenario ->
        val asked = askWithPinScreen()
        lateinit var pinScreen: ShadowActivity.IntentForResult
        scenario.onActivity { pinScreen = checkNotNull(shadowOf(it).nextStartedActivityForResult) }
        scenario.recreate()
        assertEnds(FAILED, asked)
        val next = ask()

        scenario.onActivity {
            it.activityResultRegistry.dispatchResult(pinScreen.requestCode, Activity.RESULT_OK, null)
        }
        settle()

        assertFalse(next.isCompleted)
        scenario.onActivity {
            val second = checkNotNull(shadowOf(it).nextStartedActivityForResult)
            it.activityResultRegistry.dispatchResult(second.requestCode, Activity.RESULT_OK, null)
        }
        assertEnds(AUTHENTICATED, next)
    }
}
