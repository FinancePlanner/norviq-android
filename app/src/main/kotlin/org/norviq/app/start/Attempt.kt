package org.norviq.app.start

import android.util.Log
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive

/**
 * Runs [block] and says whether it worked. What fails here is the Keystore, the disk or somebody who is told about the
 * session, in any way they like. Only the class goes to the log. A cancellation is one more way, unless it is this call
 * that is cancelled: a limit inside the store throws one too.
 */
@Suppress("TooGenericExceptionCaught")
internal suspend fun attempt(what: String, block: suspend () -> Unit): Boolean = try {
    block()
    true
} catch (e: Exception) {
    currentCoroutineContext().ensureActive()
    Log.w("Session", "Not $what: ${e.javaClass.name}")
    false
}
