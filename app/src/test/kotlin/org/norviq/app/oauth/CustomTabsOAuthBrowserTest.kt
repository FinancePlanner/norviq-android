package org.norviq.app.oauth

import android.content.ActivityNotFoundException
import android.content.ComponentName
import android.content.Intent
import android.content.IntentFilter
import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.browser.customtabs.CustomTabsIntent
import androidx.browser.customtabs.CustomTabsService
import java.lang.ref.WeakReference
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.minutes
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.SupervisorJob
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
import org.norviq.core.data.auth.oauth.OAuthException
import org.norviq.core.data.auth.oauth.OAuthException.Kind
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.android.controller.ActivityController
import org.robolectric.shadows.ShadowLog

private const val PAGE = "https://accounts.example.com/authorize?state=secret-state"

/** Has the browser as `MainActivity` has it. */
internal class StartingActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        checkNotNull(browser).attach(this)
    }

    @Deprecated("As in Android")
    override fun startActivityForResult(intent: Intent, requestCode: Int, options: Bundle?) {
        refusal?.let { throw it(intent) }
        starts++
        @Suppress("DEPRECATION")
        super.startActivityForResult(intent, requestCode, options)
    }

    /** Robolectric does not say which screen has started something. */
    var starts = 0
        private set

    companion object {
        var browser: CustomTabsOAuthBrowser? = null
        var refusal: ((Intent) -> Exception)? = null
    }
}

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
class CustomTabsOAuthBrowserTest {
    private val test = TestScope()
    private val packages = shadowOf(RuntimeEnvironment.getApplication().packageManager)
    private val redirects = OAuthRedirectBus(test.backgroundScope)
    private val browser = CustomTabsOAuthBrowser(
        redirects,
        DefaultDispatcherProvider(main = StandardTestDispatcher(test.testScheduler))
    )

    /** Not that of the test, which a call that fails would end. */
    private val callers = CoroutineScope(SupervisorJob() + StandardTestDispatcher(test.testScheduler))

    private fun open(): ActivityController<StartingActivity> {
        StartingActivity.browser = browser
        StartingActivity.refusal = null
        return Robolectric.buildActivity(StartingActivity::class.java).setup()
    }

    /** Asks, and lets it come to the tab. */
    private fun ask(): Deferred<Uri> = callers.async { browser.authenticate(PAGE, SCHEME) }.also { test.runCurrent() }

    private fun ActivityController<*>.isCovered() = apply { pause().stop() }

    private fun ActivityController<*>.isBack() = apply { restart().start().resume() }

    private fun assertWaits(call: Deferred<Uri>) {
        test.runCurrent()
        assertFalse("Already ended", call.isCompleted)
    }

    private fun assertEnds(expected: Kind, call: Deferred<Uri>) {
        test.runCurrent()
        assertTrue("Still waits", call.isCompleted)
        assertEquals(expected, (call.getCompletionExceptionOrNull() as OAuthException).kind)
    }

    private fun assertGets(expected: Uri, call: Deferred<Uri>) {
        test.runCurrent()
        assertTrue("Still waits", call.isCompleted)
        assertEquals(expected, call.getCompleted())
    }

    private fun opened(): Intent? = shadowOf(RuntimeEnvironment.getApplication()).nextStartedActivity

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

    private fun install(name: String, opensPages: Boolean, hasTabs: Boolean) {
        if (opensPages) {
            val page = ComponentName(name, "$name.Page")
            packages.addActivityIfNotPresent(page)
            packages.addIntentFilterForActivity(
                page,
                IntentFilter(Intent.ACTION_VIEW).apply {
                    addCategory(Intent.CATEGORY_DEFAULT)
                    addDataScheme("http")
                    addDataScheme("https")
                }
            )
        }
        if (hasTabs) {
            val tabs = ComponentName(name, "$name.Tabs")
            packages.addServiceIfNotPresent(tabs)
            packages.addIntentFilterForService(tabs, IntentFilter(CustomTabsService.ACTION_CUSTOM_TABS_CONNECTION))
        }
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

    /** The browser lives as long as the app. */
    @Test
    fun aScreenThatIsGoneIsNotKept() = test.runTest {
        fun openAndLeave(): WeakReference<StartingActivity> {
            val controller = open()
            val call = ask()
            val gone = WeakReference(controller.get())
            controller.pause().stop().destroy().close()
            call.cancel()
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
