package org.norviq.app.oauth

import android.content.ActivityNotFoundException
import android.content.Intent
import androidx.browser.customtabs.CustomTabsIntent
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.norviq.core.data.auth.oauth.OAuthException.Kind
import org.robolectric.RobolectricTestRunner
import org.robolectric.shadows.ShadowLog

/** What is opened, from where, and what happens if it cannot be. */
@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
class CustomTabsOAuthBrowserTest : BrowserFixture() {
    @Test
    fun theTabIsOpenedFromTheScreenAndKeepsNothing() = test.runTest {
        open()
        ask()

        val intent = checkNotNull(opened())
        assertEquals(Intent.ACTION_VIEW, intent.action)
        assertEquals(PAGE, intent.dataString)
        assertTrue(intent.getBooleanExtra(CustomTabsIntent.EXTRA_ENABLE_EPHEMERAL_BROWSING, false))
        assertEquals("In the task of the app", 0, intent.flags and Intent.FLAG_ACTIVITY_NEW_TASK)
        assertNull("One tab", opened())
    }

    /** By name: an app can have made itself the one for the addresses of a provider. */
    @Test
    fun aBrowserWithTabsIsNamedAndTheDefaultOneComesFirst() = test.runTest {
        open()

        ask()
        assertNull("Android decides", checkNotNull(opened()).`package`)

        install("a.default", opensPages = true, hasTabs = false)
        ask()
        assertNull("It has no tabs", checkNotNull(opened()).`package`)

        install("b.other", opensPages = false, hasTabs = true)
        ask()
        assertEquals("b.other", checkNotNull(opened()).`package`)

        install("a.default", opensPages = false, hasTabs = true)
        ask()
        assertEquals("a.default", checkNotNull(opened()).`package`)
    }

    /** It says that it has Custom Tabs, and is switched off for pages, for example. */
    @Test
    fun aBrowserThatDoesNotOpenThePageIsNotInsistedOn() = test.runTest {
        val screen = open()
        install("a.tabs", opensPages = false, hasTabs = true)
        val tried = mutableListOf<String?>()
        StartingActivity.refusal = { intent ->
            tried += intent.`package`
            ActivityNotFoundException().takeIf { intent.`package` != null }
        }

        val call = ask()

        assertEquals(listOf("a.tabs", null), tried)
        assertEquals(1, screen.get().starts)
        val intent = checkNotNull(opened())
        assertEquals(PAGE, intent.dataString)
        assertTrue(intent.getBooleanExtra(CustomTabsIntent.EXTRA_ENABLE_EPHEMERAL_BROWSING, false))
        assertWaits(call)
    }

    @Test
    fun ifNobodyOpensThePageItIsNotTriedForEver() = test.runTest {
        open()
        val tried = mutableListOf<String?>()
        suspend fun packagesTriedUntilItEnds(refusal: Exception): List<String?> {
            tried.clear()
            StartingActivity.refusal = {
                tried += it.`package`
                refusal
            }
            assertEnds(Kind.UNABLE_TO_START, ask())
            return tried.toList()
        }

        assertEquals("Nothing else to try", listOf(null), packagesTriedUntilItEnds(ActivityNotFoundException()))
        install("a.tabs", opensPages = false, hasTabs = true)
        assertEquals(listOf("a.tabs", null), packagesTriedUntilItEnds(ActivityNotFoundException()))
        assertEquals("It is there", listOf("a.tabs"), packagesTriedUntilItEnds(SecurityException()))
    }

    @Test
    fun withoutAScreenInSightNothingIsOpened() = test.runTest {
        assertEnds(Kind.UNABLE_TO_START, ask())

        val screen = open().isCovered()
        assertEnds(Kind.UNABLE_TO_START, ask())
        assertNull(opened())

        screen.destroy()
        assertEnds(Kind.UNABLE_TO_START, ask())
        redirects.post(callback())
        assertEquals("Nobody waits", callback(), redirects.take())
    }

    /** Beside another app, for example: it can be seen, and only does not have the keys. */
    @Test
    fun aScreenInSightIsEnough() = test.runTest {
        open().pause()

        val call = ask()

        assertEquals(PAGE, opened()?.dataString)
        assertWaits(call)
    }

    @Test
    fun theScreenThatWasUsedLastOpensTheTab() = test.runTest {
        val first = open()
        val second = open()
        first.pause().resume()

        ask()

        assertEquals(0, second.get().starts)
        assertEquals(1, first.get().starts)
    }

    /** Android quotes the address in what it throws. */
    @Test
    fun aStartThatFailsSaysNothingOfTheAddress() = test.runTest {
        open()
        listOf<(Intent) -> Exception>(
            { ActivityNotFoundException("No Activity found to handle $it ${it.dataString}") },
            { SecurityException("Permission Denial: starting $it ${it.dataString}") },
            { IllegalStateException(it.dataString) }
        ).forEach { refusal ->
            StartingActivity.refusal = refusal

            val call = ask()

            assertEnds(Kind.UNABLE_TO_START, call)
            val thrown = checkNotNull(call.getCompletionExceptionOrNull()).stackTraceToString()
            assertFalse(thrown, "example.com" in thrown || "secret-state" in thrown)
            redirects.post(callback())
            assertEquals("Nobody waits", callback(), redirects.take())
        }
        val log = ShadowLog.getLogs().filter { it.tag == "OAuth" }
        assertEquals(3, log.size)
        ShadowLog.getLogs().map { "${it.msg} ${it.throwable}" }.forEach {
            assertFalse(it, "example.com" in it || "secret-state" in it)
        }
    }

    /** Activities belong to the main thread, whoever asks. */
    @Test
    fun itIsTheMainThreadThatOpensTheTab() = test.runTest {
        open()

        val call = CoroutineScope(UnconfinedTestDispatcher(testScheduler)).async { browser.authenticate(PAGE, SCHEME) }

        assertNull("Only when it has its turn", opened())
        runCurrent()
        assertEquals(PAGE, opened()?.dataString)
        call.cancel()
    }
}
