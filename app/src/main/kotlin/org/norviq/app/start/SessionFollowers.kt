package org.norviq.app.start

import dagger.Lazy
import javax.inject.Inject
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

/** What follows the session for as long as the process lives. Each is [Lazy], and made off the main thread. */
internal class SessionFollowers @Inject constructor(
    private val environment: Lazy<SessionEnvironment>,
    private val notices: Lazy<SessionNotices>,
    private val observers: Lazy<SessionObservers>
) {
    fun startIn(scope: CoroutineScope) {
        // Reads the settings as well. The first screen needs them, and waits for what is left of that.
        scope.launch { environment.get().follow() }
        scope.launch { notices.get().follow() }
        scope.launch { observers.get().follow() }
    }
}
