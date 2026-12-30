package org.norviq.app.oauth

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Looper
import dagger.hilt.android.EntryPointAccessors
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.norviq.app.MainActivity
import org.norviq.app.NorviqApplication
import org.norviq.app.awaitStartOf
import org.norviq.app.di.DebugOAuthGraph
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowLog

/** What [OAuthRedirectActivity] does with what it is given. What Android gives it is in its test on a device. */
@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(application = NorviqApplication::class)
class RedirectInputTest {
    private val app: Context = RuntimeEnvironment.getApplication()
    private val redirects by lazy { EntryPointAccessors.fromApplication<DebugOAuthGraph>(app).redirects() }

    @Before
    fun awaitStart() = awaitStartOf(app)

    private fun start(intent: Intent): OAuthRedirectActivity {
        intent.setClass(app, OAuthRedirectActivity::class.java)
        return Robolectric.buildActivity(OAuthRedirectActivity::class.java, intent).create().get()
    }

    @Test
    fun itHandsOverTheAddressAndOpensTheApp() {
        val activity = start(Intent(Intent.ACTION_VIEW, callback()).putExtra("skipSplash", true).putExtra("other", "x"))

        assertEquals(callback(), redirects.take())
        assertTrue(activity.isFinishing)
        val opened = shadowOf(activity).nextStartedActivity
        assertEquals(ComponentName(app, MainActivity::class.java), opened.component)
        assertNull("Nothing that it was given goes on", opened.data)
        assertNull(opened.extras)
        assertEquals("As the icon does", Intent.ACTION_MAIN, opened.action)
        assertEquals(setOf(Intent.CATEGORY_LAUNCHER), opened.categories)
        assertEquals(
            Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP,
            opened.flags
        )
        assertNull(shadowOf(activity).nextStartedActivity)
    }

    /** An app can name the class, and then no filter of the manifest is asked. */
    @Test
    fun anythingButOurOwnAddressDoesNothing() {
        listOf(
            null,
            "",
            "norviqa://oauth/callback?code=c&state=s",
            "https://oauth/callback?code=c&state=s",
            "$SCHEME://oauth/bank-callback?code=c&state=s",
            "$SCHEME://oauth/callback/?code=c&state=s",
            "$SCHEME://oauth.example.com/callback?code=c&state=s",
            "$SCHEME://user@oauth/callback?code=c&state=s",
            "$SCHEME:oauth/callback?code=c&state=s",
            "content://org.norviq.app.debug/callback"
        ).forEach { address ->
            val activity = start(Intent(Intent.ACTION_VIEW).setData(address?.let(Uri::parse)))

            assertFalse("$address", redirects.hasAddress)
            assertTrue("$address", activity.isFinishing)
            assertNull("$address", shadowOf(activity).nextStartedActivity)
        }
    }

    /** With the real screen, the real browser and what they share. */
    @Test
    fun aSignInGoesFromTheAppToTheBrowserAndBack() {
        val screen = Robolectric.buildActivity(MainActivity::class.java).setup()
        val browser = EntryPointAccessors.fromApplication<DebugOAuthGraph>(app).browser()
        val call = CoroutineScope(Dispatchers.Main).async {
            browser.authenticate("https://example.com/authorize", SCHEME)
        }
        shadowOf(Looper.getMainLooper()).idle()
        assertEquals("https://example.com/authorize", shadowOf(screen.get()).nextStartedActivity?.dataString)

        start(Intent(Intent.ACTION_VIEW, callback()))
        shadowOf(Looper.getMainLooper()).idle()

        assertTrue("Still waits", call.isCompleted)
        assertEquals(callback(), call.getCompleted())
        screen.close()
    }

    @Test
    fun theAddressIsNotInTheLog() {
        start(Intent(Intent.ACTION_VIEW, callback("secret-code")))

        ShadowLog.getLogs().forEach { assertFalse("${it.msg}", "secret-code" in "${it.msg} ${it.throwable}") }
    }
}
