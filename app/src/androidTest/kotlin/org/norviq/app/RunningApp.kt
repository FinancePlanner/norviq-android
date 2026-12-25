package org.norviq.app

import android.content.Context
import android.content.Intent
import androidx.test.core.app.ActivityScenario
import androidx.test.platform.app.InstrumentationRegistry
import dagger.hilt.android.EntryPointAccessors
import org.norviq.app.di.DebugGraph

internal val app: Context get() = InstrumentationRegistry.getInstrumentation().targetContext.applicationContext

/** What the running app is made of. */
internal val graph: DebugGraph get() = EntryPointAccessors.fromApplication(app)

internal fun launchApp(skipSplash: Boolean = true): ActivityScenario<MainActivity> =
    ActivityScenario.launch(Intent(app, MainActivity::class.java).putExtra(SKIP_SPLASH, skipSplash))
