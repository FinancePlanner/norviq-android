package org.norviq.app.oauth

import android.content.ComponentName
import android.content.Intent
import android.content.IntentFilter
import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.browser.customtabs.CustomTabsService
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runCurrent
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.norviq.core.common.DefaultDispatcherProvider
import org.norviq.core.data.auth.oauth.OAuthException
import org.norviq.core.data.auth.oauth.OAuthException.Kind
import org.robolectric.Robolectric
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.android.controller.ActivityController

internal const val PAGE = "https://accounts.example.com/authorize?state=secret-state"

/** Has the browser as `MainActivity` has it. */
internal class StartingActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        checkNotNull(browser).attach(this)
    }

    @Deprecated("As in Android")
    override fun startActivityForResult(intent: Intent, requestCode: Int, options: Bundle?) {
        refusal?.invoke(intent)?.let { throw it }
        starts++
        @Suppress("DEPRECATION")
        super.startActivityForResult(intent, requestCode, options)
    }

    /** Robolectric does not say which screen has started something. */
    var starts = 0
        private set

    companion object {
        var browser: CustomTabsOAuthBrowser? = null

        /** Null for an intent that Android takes. */
        var refusal: ((Intent) -> Exception?)? = null
    }
}

/** A phone with the browser, for the tests of what it opens and of how it notices the return. */
@OptIn(ExperimentalCoroutinesApi::class)
open class BrowserFixture {
    internal val test = TestScope()
    private val packages = shadowOf(RuntimeEnvironment.getApplication().packageManager)
    internal val redirects = OAuthRedirectBus(test.backgroundScope)
    internal val browser = CustomTabsOAuthBrowser(
        redirects,
        DefaultDispatcherProvider(main = StandardTestDispatcher(test.testScheduler))
    )

    /** Not that of the test, which a call that fails would end. */
    private val callers = CoroutineScope(SupervisorJob() + StandardTestDispatcher(test.testScheduler))

    internal fun open(): ActivityController<StartingActivity> {
        StartingActivity.browser = browser
        StartingActivity.refusal = null
        return Robolectric.buildActivity(StartingActivity::class.java).setup()
    }

    /** Asks, and lets it come to the tab. */
    internal fun ask(): Deferred<Uri> = callers.async { browser.authenticate(PAGE, SCHEME) }.also { test.runCurrent() }

    internal fun ActivityController<*>.isCovered() = apply { pause().stop() }

    internal fun ActivityController<*>.isBack() = apply { restart().start().resume() }

    internal fun assertWaits(call: Deferred<Uri>) {
        test.runCurrent()
        assertFalse("Already ended", call.isCompleted)
    }

    internal fun assertEnds(expected: Kind, call: Deferred<Uri>) {
        test.runCurrent()
        assertTrue("Still waits", call.isCompleted)
        assertEquals(expected, (call.getCompletionExceptionOrNull() as OAuthException).kind)
    }

    internal fun assertGets(expected: Uri, call: Deferred<Uri>) {
        test.runCurrent()
        assertTrue("Still waits", call.isCompleted)
        assertEquals(expected, call.getCompleted())
    }

    internal fun opened(): Intent? = shadowOf(RuntimeEnvironment.getApplication()).nextStartedActivity

    internal fun install(name: String, opensPages: Boolean, hasTabs: Boolean) {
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
}
