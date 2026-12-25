package org.norviq.app.start

import javax.inject.Inject
import javax.inject.Singleton
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.delay

/** As on iOS: for this long, once each time the app starts, and not again when only its screen is opened anew. */
internal val SPLASH_TIME = 2.seconds

@Singleton
internal class SplashTime @Inject constructor() {
    @Volatile private var isOver = false

    suspend fun pass() {
        if (isOver) return
        delay(SPLASH_TIME)
        isOver = true
    }
}
