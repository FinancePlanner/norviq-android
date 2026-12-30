package org.norviq.app.security

import android.app.KeyguardManager
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.biometric.AuthenticationRequest
import androidx.biometric.AuthenticationRequest.Biometric
import androidx.biometric.AuthenticationResult
import androidx.biometric.AuthenticationResultLauncher
import androidx.biometric.BiometricPrompt
import java.lang.ref.WeakReference
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.milliseconds
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.norviq.core.common.DefaultDispatcherProvider
import org.norviq.core.data.security.DeviceAuthResult
import org.norviq.core.data.security.DeviceAuthResult.AUTHENTICATED
import org.norviq.core.data.security.DeviceAuthResult.FAILED
import org.norviq.core.data.security.DeviceAuthResult.UNAVAILABLE
import org.norviq.core.data.security.DeviceAuthenticator.Availability
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.android.controller.ActivityController
import org.robolectric.shadows.ShadowLog

private val YES = AuthenticationResult.Success(null, BiometricPrompt.AUTHENTICATION_RESULT_TYPE_DEVICE_CREDENTIAL)

private fun error(code: Int) = AuthenticationResult.Error(code, "text of the system")

/** What the library reports when a prompt was taken away. */
private val TAKEN_AWAY = error(BiometricPrompt.ERROR_CANCELED)

/** Any number but -1, which stands for a screen that gives nothing back. */
private const val PIN_SCREEN = 1

/** The library, which shows nothing here. */
private class FakeLauncher : AuthenticationResultLauncher {
    val requests = mutableListOf<AuthenticationRequest>()
    var cancels = 0
    var failure: Exception? = null

    override fun launch(input: AuthenticationRequest) {
        requests += input
        failure?.let { throw it }
    }

    override fun cancel() {
        cancels++
        failure?.let { throw it }
    }
}

/** Has the prompt as `MainActivity` has it. */
internal class AskingActivity : ComponentActivity() {
    val launcher: AuthenticationResultLauncher = FakeLauncher()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        checkNotNull(authenticator).attach(this, launcher)
    }

    companion object {
        var authenticator: BiometricDeviceAuthenticator? = null
    }
}

private val AskingActivity.library get() = launcher as FakeLauncher

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
class BiometricDeviceAuthenticatorTest {
    private val test = TestScope()
    private val context = RuntimeEnvironment.getApplication()
    private val device =
        BiometricDeviceAuthenticator(
            context,
            DefaultDispatcherProvider(main = StandardTestDispatcher(test.testScheduler))
        )

    private fun open(): ActivityController<AskingActivity> {
        AskingActivity.authenticator = device
        return Robolectric.buildActivity(AskingActivity::class.java).setup()
    }

    /** Asks, and lets it come to the prompt. */
    private fun TestScope.ask(title: String = "Unlock Norviq"): Deferred<DeviceAuthResult> =
        async { device.authenticate(title) }.also { runCurrent() }

    private fun TestScope.assertEnds(expected: DeviceAuthResult, asked: Deferred<DeviceAuthResult>) {
        runCurrent()
        assertTrue("Still waits", asked.isCompleted)
        assertEquals(expected, asked.getCompleted())
    }

    private fun TestScope.assertWaits(asked: Deferred<DeviceAuthResult>) {
        runCurrent()
        assertFalse("Already ended", asked.isCompleted)
    }

    @Test
    fun thePhoneCanBeAskedIfItHasAScreenLock() {
        val keyguard = shadowOf(context.getSystemService(KeyguardManager::class.java))

        keyguard.setIsDeviceSecure(false)
        assertEquals(Availability.NO_CREDENTIAL, device.availability())

        keyguard.setIsDeviceSecure(true)
        assertEquals(Availability.AVAILABLE, device.availability())
    }

    @Test
    fun onlySuccessIsAYes() {
        val failed = listOf(
            BiometricPrompt.ERROR_USER_CANCELED,
            BiometricPrompt.ERROR_NEGATIVE_BUTTON,
            BiometricPrompt.ERROR_CANCELED,
            BiometricPrompt.ERROR_TIMEOUT,
            BiometricPrompt.ERROR_LOCKOUT,
            BiometricPrompt.ERROR_LOCKOUT_PERMANENT
        )

        assertEquals(AUTHENTICATED, YES.toDeviceAuthResult())
        // Past every code that there is, for the ones to come.
        (-5..40).forEach {
            assertEquals("$it", if (it in failed) FAILED else UNAVAILABLE, error(it).toDeviceAuthResult())
        }
        val other = AuthenticationResult.CustomFallbackSelected(Biometric.Fallback.CustomOption("text"))
        assertEquals(UNAVAILABLE, other.toDeviceAuthResult())
    }

    @Test
    fun theAnswerIsWhatTheLibraryReports() = test.runTest {
        val screen = open().get()
        mapOf(
            YES to AUTHENTICATED,
            error(BiometricPrompt.ERROR_USER_CANCELED) to FAILED,
            error(BiometricPrompt.ERROR_HW_UNAVAILABLE) to UNAVAILABLE
        ).forEach { (result, expected) ->
            val asked = ask()
            assertWaits(asked)

            device.onResult(screen, result)

            assertEnds(expected, asked)
        }
        assertEquals("Nothing to take away", 0, screen.library.cancels)
    }

    @Test
    fun itAsksForAFingerAFaceOrTheScreenLock() = test.runTest {
        val screen = open().get()
        val asked = ask("Turn on app lock for Norviq")

        val request = screen.library.requests.single() as Biometric
        assertEquals("Turn on app lock for Norviq", request.title)
        assertEquals(listOf(Biometric.Fallback.DeviceCredential), request.authFallbacks)
        assertEquals(Biometric.Strength.Class2, request.minStrength)
        asked.cancel()
    }

    /** The library belongs to the main thread, whoever asks. */
    @Test
    fun itIsTheMainThreadThatAsks() = test.runTest {
        val screen = open().get()

        val asked = CoroutineScope(UnconfinedTestDispatcher(testScheduler)).async { device.authenticate("title") }

        assertEquals("Only when it has its turn", 0, screen.library.requests.size)
        runCurrent()
        assertEquals(1, screen.library.requests.size)
        asked.cancel()
    }

    @Test
    fun withoutAScreenNobodyCanBeAsked() = test.runTest {
        assertEnds(UNAVAILABLE, ask())

        open().pause().stop().destroy()

        assertEnds(UNAVAILABLE, ask())
    }

    /** The library would keep the question and ask it when the app is back. */
    @Test
    fun aScreenThatIsOutOfSightIsNotAsked() = test.runTest {
        val screen = open().pause().stop()

        assertEnds(FAILED, ask())
        screen.start().resume()

        assertEquals(0, screen.get().library.requests.size)
    }

    @Test
    fun whoAsksWhileThereIsAQuestionGetsNone() = test.runTest {
        val screen = open().get()
        val first = ask()

        assertEnds(FAILED, ask())

        assertEquals(1, screen.library.requests.size)
        assertEquals(0, screen.library.cancels)
        device.onResult(screen, YES)
        assertEnds(AUTHENTICATED, first)
    }

    @Test
    fun leavingTheAppEndsTheQuestion() = test.runTest {
        val screen = open()
        val asked = ask()
        screen.pause()
        assertWaits(asked)

        screen.stop()

        assertEquals("Taken away at once", 1, screen.get().library.cancels)
        device.onResult(screen.get(), YES)
        assertEnds(FAILED, asked)
    }

    @Test
    fun theEndOfTheScreenEndsTheQuestion() = test.runTest {
        val screen = open()
        val asked = ask()

        screen.pause().stop().destroy()

        assertEnds(FAILED, asked)
    }

    /** Also if it does not get to the prompt any more. */
    @Test
    fun aScreenThatGoesBeforeThePromptIsNotAsked() = test.runTest {
        val screen = open()
        val asked = async { device.authenticate("title") }

        screen.pause().stop().destroy()

        assertEnds(UNAVAILABLE, asked)
        assertEquals(0, screen.get().library.requests.size)
    }

    @Test
    fun aTurnedPhoneEndsTheQuestionAndTheNextIsAskedOnTheNewScreen() = test.runTest {
        val controller = open()
        val old = controller.get()
        val asked = ask()

        controller.recreate()
        val new = controller.get()

        assertEnds(FAILED, asked)
        assertTrue("Taken away", old.library.cancels > 0)
        val next = ask()
        assertEquals("Not before the last one is over", 0, new.library.requests.size)

        // The library reports the end of the old prompt to the new screen.
        device.onResult(new, TAKEN_AWAY)
        assertWaits(next)
        assertEquals(1, new.library.requests.size)

        device.onResult(new, YES)
        assertEnds(AUTHENTICATED, next)
    }

    /** The finger was down when the phone was turned. */
    @Test
    fun aLateYesIsNotOneForTheNextQuestion() = test.runTest {
        val controller = open()
        val asked = ask()
        controller.recreate()
        val next = ask()

        device.onResult(controller.get(), YES)

        assertEnds(FAILED, asked)
        assertWaits(next)
        next.cancel()
    }

    @Test
    fun aYesThatNobodyAskedForIsNoneForTheNextQuestion() = test.runTest {
        val screen = open().get()
        device.onResult(screen, YES)

        val asked = ask()

        assertWaits(asked)
        asked.cancel()
    }

    @Test
    fun whoeverStopsWaitingTakesThePromptAway() = test.runTest {
        val screen = open().get()
        val asked = ask()

        asked.cancel()
        runCurrent()

        assertEquals(1, screen.library.cancels)
        val next = ask()
        assertEquals(1, screen.library.requests.size)
        device.onResult(screen, TAKEN_AWAY)
        assertWaits(next)
        assertEquals(2, screen.library.requests.size)
        next.cancel()
    }

    /** It is late then, but not for ever. */
    @Test
    fun ifTheLibraryNeverReportsTheUserCanAskAgain() = test.runTest {
        val screen = open().get()
        ask().cancel()
        val next = ask()

        advanceTimeBy(MAX_SILENCE - 1.milliseconds)
        assertWaits(next)
        advanceTimeBy(1.milliseconds)
        assertEnds(FAILED, next)

        val third = ask()
        assertEquals(2, screen.library.requests.size)
        device.onResult(screen, YES)
        assertEnds(AUTHENTICATED, third)
    }

    @Test
    fun aLibraryThatFailsIsNoAnswer() = test.runTest {
        val screen = open().get()
        screen.library.failure = IllegalStateException("text of the system")

        assertEnds(UNAVAILABLE, ask())

        screen.library.failure = null
        val next = ask()
        assertEquals("Asked at once", 2, screen.library.requests.size)
        device.onResult(screen, YES)
        assertEnds(AUTHENTICATED, next)
        val logged = ShadowLog.getLogs().filter { it.tag == "AppLock" }.map { it.msg to it.throwable }
        assertTrue("$logged", logged.isNotEmpty())
        logged.forEach { assertEquals("Phone's unlock failed: java.lang.IllegalStateException" to null, it) }
    }

    /** Two windows of the app, side by side or one over the other. */
    @Test
    fun theScreenThatWasUsedLastAsks() = test.runTest {
        val first = open()
        val second = open()
        first.pause().resume()
        val asked = ask()
        assertEquals(1, first.get().library.requests.size)
        assertEquals(0, second.get().library.requests.size)

        second.pause().stop().destroy()
        device.onResult(second.get(), YES)
        assertWaits(asked)

        device.onResult(first.get(), YES)
        assertEnds(AUTHENTICATED, asked)
        first.pause().stop()
        val screen = open()
        assertTrue(ask().isActive)
        assertEquals("The one in sight", 1, screen.get().library.requests.size)
        screen.pause().stop().destroy()
    }

    /** Side by side, both are in sight, and so is the prompt. */
    @Test
    fun usingAnotherScreenDoesNotEndTheQuestion() = test.runTest {
        val first = open()
        val second = open()
        val asked = ask()

        second.pause()
        first.pause().resume()

        assertWaits(asked)
        device.onResult(second.get(), YES)
        assertEnds(AUTHENTICATED, asked)
    }

    /** Nobody is left who could report it. */
    @Test
    fun theEndOfAScreenEndsTheWaitForItsLastPrompt() = test.runTest {
        val first = open()
        val second = open()
        ask().cancel()
        val next = ask()
        assertEquals(1, second.get().library.requests.size)

        second.pause().stop().destroy()

        assertWaits(next)
        assertEquals("Asked at once", 1, first.get().library.requests.size)
        next.cancel()
    }

    /** Up to Android 10 the PIN has a screen of its own. */
    @Test
    fun thePhonesOwnPinScreenDoesNotEndTheQuestion() = test.runTest {
        val screen = open()
        val asked = ask()
        device.onScreenOpened(screen.get(), PIN_SCREEN)
        screen.pause().stop()
        advanceTimeBy(1.hours)
        assertWaits(asked)

        screen.start()
        device.onResult(screen.get(), YES)

        screen.resume()
        assertEnds(AUTHENTICATED, asked)
        assertEquals(0, screen.get().library.cancels)
    }

    /** Android opens every screen with the same method. It is only for the PIN screen that somebody waits. */
    @Test
    fun aScreenThatGivesNothingBackIsNotThePinScreen() = test.runTest {
        val screen = open()
        val asked = ask()
        device.onScreenOpened(screen.get(), -1)

        screen.pause().stop()

        assertEnds(FAILED, asked)
        assertEquals("Taken away at once", 1, screen.get().library.cancels)
    }

    /** The PIN screen was left open somewhere else, and may still answer. */
    @Test
    fun aReturnWithoutAnAnswerFromThePinScreenEndsTheQuestion() = test.runTest {
        val screen = open()
        val asked = ask()
        device.onScreenOpened(screen.get(), PIN_SCREEN)
        screen.pause().stop().start().resume()
        advanceTimeBy(MAX_SILENCE - 1.milliseconds)
        assertWaits(asked)
        advanceTimeBy(1.milliseconds)
        assertEnds(FAILED, asked)

        repeat(2) {
            val next = ask()
            advanceTimeBy(MAX_SILENCE)
            assertEnds(FAILED, next)
        }
        assertEquals("Its yes could be taken for one to the next", 1, screen.get().library.requests.size)

        device.onResult(screen.get(), YES)
        val last = ask()
        assertWaits(last)
        assertEquals(2, screen.get().library.requests.size)
        last.cancel()
    }

    /** Nothing tells of a pause then: the app has been paused already. */
    @Test
    fun aPinScreenThatOpensOverAPausedScreenIsComeBackFromToo() = test.runTest {
        val screen = open().pause()
        val asked = ask()
        device.onScreenOpened(screen.get(), PIN_SCREEN)
        screen.stop().start().resume()

        advanceTimeBy(MAX_SILENCE)

        assertEnds(FAILED, asked)
    }

    /**
     * The user has left the PIN screen where it was, and something has opened the app once more, over it. The first
     * screen hears nothing of that.
     */
    @Test
    fun aPinScreenUnderAnotherScreenOfTheAppDoesNotStandInItsWay() = test.runTest {
        val first = open()
        val asked = ask()
        device.onScreenOpened(first.get(), PIN_SCREEN)
        first.pause().stop()

        val second = open()

        assertEnds(FAILED, asked)
        val next = ask()
        assertEquals("Asked at once", 1, second.get().library.requests.size)
        device.onResult(first.get(), YES)
        assertWaits(next)
        device.onResult(second.get(), YES)
        assertEnds(AUTHENTICATED, next)
    }

    /** Its PIN screen lies over it, and may be answered or not. */
    @Test
    fun backOnTheFirstScreenTheUserCanBeAskedOnceItsPinScreenHasAnswered() = test.runTest {
        val first = open()
        val asked = ask()
        device.onScreenOpened(first.get(), PIN_SCREEN)
        first.pause().stop()
        val second = open()
        assertEnds(FAILED, asked)
        second.pause().stop().destroy()
        first.start().resume()

        val early = ask()
        advanceTimeBy(MAX_SILENCE)
        assertEnds(FAILED, early)
        assertEquals("Its yes could be taken for one to this", 1, first.get().library.requests.size)

        device.onResult(first.get(), YES)
        val next = ask()
        assertWaits(next)
        assertEquals(2, first.get().library.requests.size)
        device.onResult(first.get(), YES)
        assertEnds(AUTHENTICATED, next)
    }

    /** While somebody waits for the last prompt of one screen, another one comes that has not reported either. */
    @Test
    fun aScreenThatComesMeanwhileIsNotAskedOnBeforeItsLastPromptIsOver() = test.runTest {
        val first = open()
        ask()
        device.onScreenOpened(first.get(), PIN_SCREEN)
        first.pause().stop()
        val second = open()
        runCurrent()
        ask().cancel()
        val next = ask()
        second.pause().stop()
        first.start().resume()

        device.onResult(second.get(), TAKEN_AWAY)

        assertEnds(FAILED, next)
        assertEquals(1, first.get().library.requests.size)
    }

    /** The question was over just before, and the PIN screen comes all the same. It cannot be taken away. */
    @Test
    fun aPinScreenThatOpensAfterItsQuestionIsNotGivenUpEither() = test.runTest {
        val screen = open().get()
        ask().cancel()
        runCurrent()
        device.onScreenOpened(screen, PIN_SCREEN)

        repeat(2) {
            val next = ask()
            advanceTimeBy(MAX_SILENCE)
            assertEnds(FAILED, next)
        }

        assertEquals(1, screen.library.requests.size)
    }

    /** A question can come between the two, and the PIN screen opens while the app itself is still coming up. */
    @Test
    fun comingUpIsNoReturnFromThePinScreen() = test.runTest {
        AskingActivity.authenticator = device
        val screen = Robolectric.buildActivity(AskingActivity::class.java).create().start()
        val asked = ask()
        device.onScreenOpened(screen.get(), PIN_SCREEN)
        screen.resume()
        screen.pause().stop()

        advanceTimeBy(1.hours)

        assertWaits(asked)
        screen.destroy()
        assertEnds(FAILED, asked)
    }

    @Test
    fun aPinScreenDoesNotOutliveTheScreenThatOpenedIt() = test.runTest {
        val screen = open()
        val asked = ask()
        device.onScreenOpened(screen.get(), PIN_SCREEN)

        screen.pause().stop().destroy()

        assertEnds(FAILED, asked)
        val next = open().get()
        val second = ask()
        assertEquals("Nobody is left who could answer", 1, next.library.requests.size)
        second.cancel()
    }

    /** What another screen opens says nothing about this one. */
    @Test
    fun onlyAScreenOpenedForTheQuestionIsThePinScreen() = test.runTest {
        val first = open()
        val second = open()
        val asked = ask()
        device.onScreenOpened(first.get(), PIN_SCREEN)

        second.pause().stop()

        assertEnds(FAILED, asked)
        device.onResult(second.get(), TAKEN_AWAY)
        device.onScreenOpened(first.get(), PIN_SCREEN)
        val next = ask()
        first.pause().stop()
        assertEnds(FAILED, next)
    }

    @Test
    fun aScreenThatIsGoneIsNotKept() = test.runTest {
        fun openAndLeave(): WeakReference<AskingActivity> {
            val controller = open()
            ask()
            val gone = WeakReference(controller.get())
            controller.pause().stop().destroy().close()
            return gone
        }
        val gone = openAndLeave()
        runCurrent()

        repeat(20) {
            if (gone.get() != null) System.gc()
        }

        assertNull(gone.get())
    }
}
