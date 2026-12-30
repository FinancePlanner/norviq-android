package org.norviq.core.data.security

import android.content.ContentResolver
import android.os.SystemClock
import android.provider.Settings
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds

/** The time as the phone counts it for itself. Unlike its clock, nobody can set it. */
internal interface BootClock {
    /** How long ago the phone was started, its sleep included. */
    fun sinceBoot(): Duration

    /** How often the phone has been started, which tells one start from the next. Null if Android does not say. */
    fun bootCount(): Int?
}

internal class PhoneBootClock(private val settings: ContentResolver) : BootClock {
    // Not nanoTime, which stands still while the phone sleeps.
    override fun sinceBoot(): Duration = SystemClock.elapsedRealtime().milliseconds

    /** Android counts from 1. */
    override fun bootCount(): Int? = Settings.Global.getInt(settings, Settings.Global.BOOT_COUNT, 0).takeIf { it > 0 }
}
