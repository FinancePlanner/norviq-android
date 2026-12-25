package org.norviq.app.start

import dagger.Lazy
import java.util.concurrent.atomic.AtomicBoolean
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import org.norviq.app.di.AppScope
import org.norviq.core.analytics.Analytics
import org.norviq.core.analytics.CrashReporter
import org.norviq.core.datastore.SettingsRepository

/**
 * What happens when the app starts, in this order: crash reports, then the settings and the saved session off the main
 * thread, and after the first frame analytics. All but the first are [Lazy], so that a crash while one is made is
 * reported too.
 */
@Singleton
internal class AppStart @Inject constructor(
    private val crashReporter: CrashReporter,
    private val settings: Lazy<SettingsRepository>,
    private val session: Lazy<SessionAccess>,
    private val identity: Lazy<SessionIdentity>,
    private val analytics: Lazy<Analytics>,
    @param:AppScope private val scope: CoroutineScope
) {
    private val hasShown = AtomicBoolean()

    /** The first thing `Application.onCreate` does. */
    fun onCreate() {
        crashReporter.start()
        // The first screen needs them, and waits for what is left of this read.
        scope.launch { settings.get() }
        session.get().read()
        scope.launch { identity.get().follow() }
    }

    /** Called once a screen has drawn its first frame. Does nothing after the first time. */
    fun onFirstFrame() {
        if (!hasShown.compareAndSet(false, true)) return
        scope.launch {
            // If the last user is gone, the services have to know before they send anything. If the session cannot be
            // read, that user is still the one.
            if (session.get().awaitRead()) identity.get().awaitSettled()
            analytics.get().start()
            analytics.get().track("App Launched")
        }
    }
}
