package org.norviq.app.oauth

import android.net.Uri
import java.lang.ref.WeakReference
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.minutes
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.norviq.core.data.auth.oauth.OAuthException.Kind
import org.robolectric.RobolectricTestRunner

/** How a call that waits for the browser ends. */
@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
class BrowserReturnTest : BrowserFixture() {
    @Test
    fun theAddressEndsTheWait() = test.runTest {
        val screen = open()
        val call = ask()
        screen.isCovered()
        advanceTimeBy(5.minutes)
        assertWaits(call)

        redirects.post(callback())

        assertGets(callback(), call)
        assertNull("Nobody else finds it", redirects.take())
    }

    @Test
    fun whoComesBackWithoutAnAddressHasCancelled() = test.runTest {
        val screen = open()
        val call = ask()
        screen.isCovered()
        advanceTimeBy(1.minutes)

        screen.isBack()
        runCurrent()
        advanceTimeBy(749.milliseconds)
        assertWaits(call)

        advanceTimeBy(1.milliseconds)
        assertEnds(Kind.CANCELLED, call)
    }

    @Test
    fun anAddressThatComesAMomentAfterTheAppIsInTime() = test.runTest {
        val screen = open()
        val call = ask()
        screen.isCovered()
        screen.isBack()
        runCurrent()
        advanceTimeBy(500.milliseconds)

        redirects.post(callback())

        assertGets(callback(), call)
    }

    /** The app is not even stopped then, and nobody has looked in between. */
    @Test
    fun aTabThatIsClosedAtOnceIsNoticed() = test.runTest {
        val screen = open()
        val call = ask()

        screen.pause().resume()
        advanceTimeBy(751.milliseconds)

        assertEnds(Kind.CANCELLED, call)
    }

    /** It is in front for a moment longer, until Android opens the tab. A slow phone takes its time. */
    @Test
    fun theScreenThatTheTabIsOpenedFromHasNotComeBack() = test.runTest {
        open()
        val call = ask()

        advanceTimeBy(5.minutes)

        assertWaits(call)
    }

    /** Beside another app two screens can be in front at once, on Android 10 and later. */
    @Test
    fun oneScreenThatIsLeftDoesNotHideTheOther() = test.runTest {
        val first = open()
        val call = ask()
        first.isCovered().isBack()
        val second = open()

        first.pause()
        advanceTimeBy(751.milliseconds)

        assertEnds(Kind.CANCELLED, call)
        second.pause()
    }

    /** Android makes the screen anew when the user is back. */
    @Test
    fun aPhoneThatWasTurnedInTheTabIsComeBackToAsWell() = test.runTest {
        val old = open()
        val call = ask()
        old.isCovered().destroy()
        assertWaits(call)

        open()
        advanceTimeBy(751.milliseconds)

        assertEnds(Kind.CANCELLED, call)
    }

    @Test
    fun anAddressIsForTheCallAlsoAfterThePhoneWasTurned() = test.runTest {
        val old = open()
        val call = ask()
        old.isCovered().destroy()

        redirects.post(callback())
        open()

        assertGets(callback(), call)
    }

    /** While it is made anew under the tab, a screen is in front for a moment on older phones. */
    @Test
    fun aScreenThatIsCoveredAgainAtOnceIsNoReturn() = test.runTest {
        val screen = open()
        val call = ask()
        screen.isCovered().isBack()
        runCurrent()
        advanceTimeBy(700.milliseconds)
        screen.isCovered()
        advanceTimeBy(5.minutes)
        assertWaits(call)

        screen.isBack()
        advanceTimeBy(751.milliseconds)

        assertEnds(Kind.CANCELLED, call)
    }

    /** A browser beside the app never covers it. */
    @Test
    fun nobodyWaitsForEver() = test.runTest {
        open()
        val call = ask()

        advanceTimeBy(10.minutes)
        assertWaits(call)
        advanceTimeBy(1.minutes + 1.milliseconds)

        assertEnds(Kind.CANCELLED, call)
    }

    @Test
    fun anAddressWithAnotherSchemeIsIgnored() = test.runTest {
        open()
        val call = ask()

        redirects.post(Uri.parse("norviqa://oauth/callback?code=c&state=s"))
        assertWaits(call)

        redirects.post(callback())
        assertGets(callback(), call)
    }

    @Test
    fun anAddressFromBeforeIsNotForThisCall() = test.runTest {
        val screen = open()
        redirects.post(callback("old"))

        val call = ask()
        assertWaits(call)

        screen.isCovered().isBack()
        advanceTimeBy(751.milliseconds)
        assertEnds(Kind.CANCELLED, call)
        assertNull(redirects.take())
    }

    @Test
    fun aSecondCallEndsTheFirst() = test.runTest {
        open()
        val first = ask()
        val second = ask()

        assertEnds(Kind.CANCELLED, first)
        assertWaits(second)
        redirects.post(callback())
        assertGets(callback(), second)
    }

    /** What comes then is for the next process, or for nobody. */
    @Test
    fun aCallThatIsCalledOffNoLongerWaits() = test.runTest {
        open()
        val call = ask()

        call.cancel()
        runCurrent()
        redirects.post(callback())

        assertEquals(callback(), redirects.take())
    }

    /** The browser lives as long as the app, and a call can wait for minutes. Android makes a screen anew meanwhile. */
    @Test
    fun aScreenThatIsGoneIsNotKeptWhileACallStillWaits() = test.runTest {
        fun openAskAndLeave(): Pair<WeakReference<StartingActivity>, Deferred<Uri>> {
            val controller = open()
            val call = ask()
            controller.pause().stop().destroy().close()
            return WeakReference(controller.get()) to call
        }
        val (gone, call) = openAskAndLeave()
        runCurrent()

        repeat(20) {
            if (gone.get() != null) System.gc()
        }

        assertNull(gone.get())
        assertWaits(call)
        call.cancel()
    }
}
