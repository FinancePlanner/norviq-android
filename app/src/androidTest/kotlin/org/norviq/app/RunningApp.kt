package org.norviq.app

import android.content.Context
import android.content.Intent
import android.content.res.Configuration
import android.os.SystemClock
import androidx.test.core.app.ActivityScenario
import androidx.test.platform.app.InstrumentationRegistry
import dagger.hilt.android.EntryPointAccessors
import org.norviq.app.di.DebugGraph

internal val app: Context get() = InstrumentationRegistry.getInstrumentation().targetContext.applicationContext

/** What the running app is made of. */
internal val graph: DebugGraph get() = EntryPointAccessors.fromApplication(app)

internal fun launchApp(skipSplash: Boolean = true): ActivityScenario<MainActivity> =
    ActivityScenario.launch(Intent(app, MainActivity::class.java).putExtra(SKIP_SPLASH, skipSplash))

internal const val WAIT_MILLIS = 20_000L

internal fun ActivityScenario<MainActivity>.configuration(): Configuration {
    lateinit var found: Configuration
    onActivity { found = it.resources.configuration }
    return found
}

/**
 * Until the activity is one that [isDone]. The Compose rule waits for the next frame of every activity it sees, for
 * ever if that one is made anew meanwhile. So it is not asked before the new one is there.
 */
internal fun ActivityScenario<MainActivity>.await(isDone: Configuration.() -> Boolean) {
    val end = SystemClock.uptimeMillis() + WAIT_MILLIS
    while (!configuration().isDone()) {
        check(SystemClock.uptimeMillis() < end) { "Still ${configuration()}" }
        SystemClock.sleep(50)
    }
}
