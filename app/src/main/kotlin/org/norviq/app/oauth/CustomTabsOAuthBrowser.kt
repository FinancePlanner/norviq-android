package org.norviq.app.oauth

import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Intent
import android.net.Uri
import android.util.Log
import androidx.activity.ComponentActivity
import androidx.annotation.MainThread
import androidx.browser.customtabs.CustomTabsClient
import androidx.browser.customtabs.CustomTabsIntent
import androidx.browser.customtabs.CustomTabsService
import androidx.core.net.toUri
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.minutes
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import org.norviq.core.common.DispatcherProvider
import org.norviq.core.data.auth.oauth.OAuthBrowser
import org.norviq.core.data.auth.oauth.OAuthException
import org.norviq.core.data.auth.oauth.OAuthException.Kind

/** The address can come a moment after the app is in front again. */
private val GRACE = 750.milliseconds

/** The server has forgotten the flow by then. For a browser that opens beside the app and never hides it. */
private val MAX_STAY = 11.minutes

/**
 * Opens the page of the provider in a Custom Tab, or in a browser that has none, from the screen of the app that was
 * used last. The tab is in the task of the app, so Back leads to the app.
 *
 * Nobody tells the app that a tab was closed. The sign is that a screen of the app is in front again, for [GRACE] and
 * without an address: any of them, since one that was turned meanwhile is made anew. The process as a whole gives no
 * sign that one can rely on. It counts as left only 700 ms after its last screen is, so it does not notice a tab that
 * is closed at once.
 */
@Singleton
internal class CustomTabsOAuthBrowser @Inject constructor(
    private val redirects: OAuthRedirectBus,
    private val dispatchers: DispatcherProvider
) : OAuthBrowser {
    /** One time that a screen is in front. The next time is another one. A call keeps it, so it does not say which. */
    private class Front

    /** Null while something else is in front. */
    private val front = MutableStateFlow<Front?>(null)

    /** The one that was used last is the last. */
    private val screens = mutableListOf<ComponentActivity>()

    /** A tab can be opened from [screen] from now on, until it ends. */
    @MainThread
    fun attach(screen: ComponentActivity) {
        screens += screen
        var last: Front? = null
        screen.lifecycle.addObserver(
            LifecycleEventObserver { _, event ->
                when (event) {
                    Lifecycle.Event.ON_RESUME -> {
                        screens -= screen
                        screens += screen
                        last = Front()
                        front.value = last
                    }

                    Lifecycle.Event.ON_PAUSE -> if (front.value === last) front.value = null

                    Lifecycle.Event.ON_DESTROY -> screens -= screen

                    else -> Unit
                }
            }
        )
    }

    override suspend fun authenticate(url: String, expectedScheme: String): Uri = withContext(dispatchers.main) {
        val call = redirects.begin(expectedScheme)
        try {
            val before = front.value
            open(url)
            val watch = launch {
                withTimeoutOrNull(MAX_STAY) { awaitReturn(before) }
                call.address.completeExceptionally(OAuthException(Kind.CANCELLED))
            }
            try {
                call.address.await()
            } finally {
                watch.cancel()
            }
        } finally {
            redirects.end(call)
        }
    }

    /** What goes wrong has the address in its message, so that is neither passed on nor logged. */
    @Suppress("TooGenericExceptionCaught")
    private fun open(url: String) {
        val screen = screens.lastOrNull { it.lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED) }
        val isOpen = screen != null && try {
            openFrom(screen, url)
            true
        } catch (e: Exception) {
            Log.w("OAuth", "Browser not opened: ${e.javaClass.name}")
            false
        }
        if (!isOpen) throw OAuthException(Kind.UNABLE_TO_START)
    }

    private fun openFrom(screen: Activity, url: String) {
        val tab = CustomTabsIntent.Builder().setEphemeralBrowsingEnabled(true).build()
        // By name, or an app of the provider that opens such addresses could take it.
        val browser = browserFor(screen)
        try {
            tab.intent.setPackage(browser)
            tab.launchUrl(screen, url.toUri())
        } catch (e: ActivityNotFoundException) {
            if (browser == null) throw e
            // It has Custom Tabs, and still opens no pages.
            tab.intent.setPackage(null)
            tab.launchUrl(screen, url.toUri())
        }
    }

    /** The default browser if it has Custom Tabs, or else any that has. Null if there is none: Android decides. */
    private fun browserFor(screen: Activity): String? {
        val withTabs = screen.packageManager
            .queryIntentServices(Intent(CustomTabsService.ACTION_CUSTOM_TABS_CONNECTION), 0)
            .map { it.serviceInfo.packageName }
        return CustomTabsClient.getPackageName(screen, withTabs)
    }

    /** [before] is the time that the tab was opened in, which goes on for a moment. */
    private suspend fun awaitReturn(before: Front?) {
        do {
            val now = front.first { it != null && it !== before }
            val hasLeft = withTimeoutOrNull(GRACE) {
                front.first { it !== now }
                true
            }
        } while (hasLeft == true)
    }
}
