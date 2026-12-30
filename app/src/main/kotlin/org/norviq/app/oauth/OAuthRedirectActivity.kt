package org.norviq.app.oauth

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import dagger.hilt.android.AndroidEntryPoint
import javax.inject.Inject
import org.norviq.app.BuildConfig
import org.norviq.app.MainActivity

/**
 * Where the browser comes back to. Hands the address over and brings the app to the front, which closes the tab.
 *
 * Any app can start it, and with any address if it names this class. So nothing but the address is read, and one that
 * does not have the right form does nothing at all.
 */
@AndroidEntryPoint
class OAuthRedirectActivity : ComponentActivity() {
    @Inject internal lateinit var redirects: OAuthRedirectBus

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val address = intent.data?.takeIf { it.isCallback() }
        if (address != null) {
            redirects.post(address)
            startActivity(appAsByItsIcon())
        }
        finish()
    }

    /**
     * If the app was not there, its task begins with this. The icon brings back a task that began the same way, and
     * opens a second screen in any other.
     */
    private fun appAsByItsIcon() = Intent(Intent.ACTION_MAIN)
        .addCategory(Intent.CATEGORY_LAUNCHER)
        .setClass(this, MainActivity::class.java)
        .addFlags(
            // The app is in another task than this activity.
            Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
        )

    private fun Uri.isCallback() =
        scheme == BuildConfig.OAUTH_SCHEME && encodedAuthority == "oauth" && encodedPath == "/callback"
}
