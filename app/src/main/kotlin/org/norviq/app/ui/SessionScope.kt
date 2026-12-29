package org.norviq.app.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.key
import androidx.lifecycle.viewmodel.compose.LocalViewModelStoreOwner
import androidx.lifecycle.viewmodel.compose.rememberViewModelStoreOwner
import androidx.lifecycle.viewmodel.compose.rememberViewModelStoreProvider

/**
 * Gives [content] view models of its own, so that nothing of one session is there for the next. They go when [content]
 * does, but outlive the activity when that is made anew. The activity itself would keep one view model for everybody
 * who signs in while it is open. What they save is kept by whoever calls this, and it has to be removed there.
 *
 * A visit to the signed-out screens is one too, with a [sessionId] of its own: what was typed to sign in is not there
 * after the next sign-out.
 */
@Composable
internal fun SessionScope(sessionId: String, content: @Composable () -> Unit) {
    key(sessionId) {
        val stores = rememberViewModelStoreProvider(key = sessionId)
        CompositionLocalProvider(
            LocalViewModelStoreOwner provides rememberViewModelStoreOwner(sessionId, stores),
            content = content
        )
    }
}
