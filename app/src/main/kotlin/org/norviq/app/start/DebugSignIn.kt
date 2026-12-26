package org.norviq.app.start

import androidx.annotation.StringRes

/** A way into the app without an account. Only the sources of the debug build have one, its text included. */
internal interface DebugSignIn {
    @get:StringRes val title: Int

    /** Saves a made-up session, as signing in would a real one. */
    suspend fun signIn()
}
