package org.norviq.core.data.auth.oauth

import android.net.Uri

/** The browser that the user signs in to the provider with. The app has it, for it needs a screen to start from. */
interface OAuthBrowser {
    /**
     * Opens [url], and waits until the browser sends the user back to an address with the scheme [expectedScheme],
     * which it returns. Any app can open such an address, so nothing about it is certain.
     *
     * @throws OAuthException `CANCELLED` if the user came back without, `UNABLE_TO_START` if there is no browser.
     */
    suspend fun authenticate(url: String, expectedScheme: String): Uri
}
