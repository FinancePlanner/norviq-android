package org.norviq.core.designsystem

import android.app.Application
import android.content.pm.ApplicationInfo

/** An app whose manifest says `supportsRtl`: without it Android ignores the direction of the phone's language. */
class RightToLeftApp : Application() {
    override fun onCreate() {
        super.onCreate()
        applicationInfo.flags = applicationInfo.flags or ApplicationInfo.FLAG_SUPPORTS_RTL
    }
}
