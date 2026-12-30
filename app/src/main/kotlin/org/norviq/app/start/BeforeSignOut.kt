package org.norviq.app.start

import android.util.Log
import dagger.Lazy
import javax.inject.Inject
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.joinAll
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import org.norviq.app.di.AppScope
import org.norviq.core.analytics.Analytics
import org.norviq.core.data.auth.SessionEndStep
import org.norviq.core.data.auth.SignOutUseCase.Source
import org.norviq.core.network.SessionTokens

/** All steps before a sign-out together get no longer than this. Somebody is waiting to be signed out. */
internal const val BEFORE_END_MILLIS = 3_000L

/**
 * What a sign-out that somebody chose does while the session is still there. Both are [Lazy]: the steps bring the HTTP
 * client with them, and the start of the app makes this on the main thread.
 *
 * Nothing here can stop the sign-out: one that cannot even be made is left out.
 */
internal class BeforeSignOut @Inject constructor(
    private val steps: Lazy<Set<@JvmSuppressWildcards SessionEndStep>>,
    private val analytics: Lazy<Analytics>,
    @param:AppScope private val scope: CoroutineScope
) {
    /** What the user has chosen, as an event. No [source] is one of our own menus, or a part of something else. */
    suspend fun track(source: Source?) {
        when (source) {
            Source.SETTINGS, Source.LOCK_OVERLAY, Source.IMPORT_MENU ->
                attempt("counted") { analytics.get().track("user_logged_out") }

            Source.TOO_MANY_CODES, null -> Unit
        }
    }

    /**
     * Runs every step, all at once. Returns when all are over, or after [BEFORE_END_MILLIS]: a step that takes longer
     * is called off, and one that does not listen to that is left behind.
     */
    suspend fun run(tokens: SessionTokens) {
        var made = emptySet<SessionEndStep>()
        attempt("prepared for the end") { made = steps.get() }
        val running = made.map { scope.launch { attempt("done before the end") { it.beforeEnd(tokens) } } }
        if (withTimeoutOrNull(BEFORE_END_MILLIS) { running.joinAll() } != null) return
        Log.w("Session", "Not all done before the end: no answer")
        running.forEach { it.cancel() }
    }
}
