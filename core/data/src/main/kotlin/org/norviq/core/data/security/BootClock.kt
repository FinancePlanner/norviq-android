package org.norviq.core.data.security

import android.content.ContentResolver
import android.os.SystemClock
import android.provider.Settings
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds

/** The time as the phone counts it for itself. Unlike its clock, no app and no setting of the phone can change it. */
internal interface BootClock {
    /** How long ago the phone was started, its sleep included. */
    fun sinceBoot(): Duration

    /** How often the phone has been started, which tells one start from the next. Null if Android does not say. */
    fun bootCount(): Int?
}

internal class PhoneBootClock(private val settings: ContentResolver) : BootClock {
    /** The count, once Android has said it: it cannot change within a process. */
    @Volatile private var known: Int? = null

    // Not nanoTime, which stands still while the phone sleeps.
    override fun sinceBoot(): Duration = SystemClock.elapsedRealtime().milliseconds

    override fun bootCount(): Int? = known ?: ask()?.also { known = it }

    /** Android counts from 1. */
    private fun ask(): Int? = Settings.Global.getInt(settings, Settings.Global.BOOT_COUNT, 0).takeIf { it > 0 }
}
