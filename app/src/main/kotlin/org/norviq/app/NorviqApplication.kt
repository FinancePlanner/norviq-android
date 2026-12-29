package org.norviq.app

import android.app.Application
import android.os.StrictMode
import dagger.hilt.android.HiltAndroidApp
import javax.inject.Inject
import org.norviq.app.start.AppStart

@HiltAndroidApp
class NorviqApplication : Application() {
    @Inject internal lateinit var start: AppStart

    override fun onCreate() {
        super.onCreate()
        start.onCreate()
        if (BuildConfig.DEBUG) logWhatIsTooStrict()
    }

    /** Writes to the log what blocks the main thread, and what is never closed. */
    private fun logWhatIsTooStrict() {
        StrictMode.setThreadPolicy(StrictMode.ThreadPolicy.Builder().detectAll().penaltyLog().build())
        StrictMode.setVmPolicy(
            StrictMode.VmPolicy
                .Builder()
                .detectActivityLeaks()
                .detectLeakedClosableObjects()
                .detectLeakedRegistrationObjects()
                .detectLeakedSqlLiteObjects()
                .penaltyLog()
                .build()
        )
    }
}
