package org.norviq.app.oauth

import android.net.Uri
import java.lang.ref.WeakReference
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.job
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.norviq.core.data.auth.oauth.OAuthException
import org.norviq.core.data.auth.oauth.OAuthException.Kind
import org.robolectric.RobolectricTestRunner

internal const val SCHEME = "org.norviq.app.debug"

internal fun callback(code: String = "c"): Uri = Uri.parse("$SCHEME://oauth/callback?code=$code&state=s")

/** Who gets an address, and for how long it stays. */
@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
class OAuthRedirectBusTest {
    private val test = TestScope()
    private val redirects = OAuthRedirectBus(test.backgroundScope)

    @Test
    fun anAddressThatNobodyWaitsForIsTakenOnce() {
        assertFalse(redirects.hasAddress)
        redirects.post(callback())
        assertTrue(redirects.hasAddress)

        assertEquals(callback(), redirects.take())

        assertFalse(redirects.hasAddress)
        assertNull(redirects.take())
    }

    @Test
    fun theCallThatWaitsGetsItAndNobodyElse() = test.runTest {
        val call = redirects.begin(SCHEME)

        redirects.post(callback())
        assertEquals(callback(), call.address.await())
        // The browser can send it twice.
        redirects.post(callback())
        redirects.end(call)

        assertNull(redirects.take())
    }

    @Test
    fun aCallGetsNothingThatCameBeforeIt() {
        redirects.post(callback("old"))

        val call = redirects.begin(SCHEME)

        assertFalse(call.address.isCompleted)
        redirects.end(call)
        assertNull("Nor does anybody after it", redirects.take())
    }

    @Test
    fun aNewCallTakesThePlaceOfTheOneBefore() = test.runTest {
        val first = redirects.begin(SCHEME)
        val second = redirects.begin(SCHEME)

        assertEquals(Kind.CANCELLED, (first.address.getCompletionExceptionOrNull() as OAuthException).kind)
        // The first one ends in its own time.
        redirects.end(first)
        redirects.post(callback())

        assertEquals(callback(), second.address.await())
    }

    @Test
    fun afterTheEndOfACallAnAddressStaysAgain() {
        redirects.end(redirects.begin(SCHEME))

        redirects.post(callback())

        assertEquals(callback(), redirects.take())
    }

    @Test
    fun anAddressDoesNotStayForEver() = test.runTest {
        redirects.post(callback("first"))
        advanceTimeBy(9.minutes)
        redirects.post(callback("second"))
        advanceTimeBy(9.minutes)
        assertTrue("Each has its own time", redirects.hasAddress)

        advanceTimeBy(1.minutes + 1.seconds)
        runCurrent()

        assertFalse(redirects.hasAddress)
    }

    /** The code in it signs somebody in, so it is not kept in memory by whoever counted its time. */
    @Test
    fun nothingHoldsAnAddressThatIsUsedOrReplaced() = test.runTest {
        assertIsLetGo("Taken") { redirects.take() }
        assertIsLetGo("A call begins") { redirects.end(redirects.begin(SCHEME)) }
        assertIsLetGo("Another one comes", timersAfter = 1) { redirects.post(callback("newer")) }
        assertEquals("That is the one that stays", callback("newer"), redirects.take())
        assertIsLetGo("Its time is over") { advanceTimeBy(11.minutes) }
    }

    private fun TestScope.assertIsLetGo(what: String, timersAfter: Int = 0, step: () -> Unit) {
        val address = callback("used").let {
            redirects.post(it)
            WeakReference(it)
        }
        runCurrent()

        step()
        runCurrent()

        val timers = backgroundScope.coroutineContext.job.children.count { it.isActive }
        assertEquals("$what: timers", timersAfter, timers)
        repeat(20) {
            if (address.get() != null) System.gc()
        }
        assertNull(what, address.get())
    }
}
