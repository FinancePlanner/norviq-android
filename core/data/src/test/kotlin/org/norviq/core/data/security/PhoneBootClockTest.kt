package org.norviq.core.data.security

import android.content.Context
import android.provider.Settings
import android.provider.Settings.Global.BOOT_COUNT
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment

/** What it makes of the setting. That a real phone has one, `PhoneBootClockOnDeviceTest` shows. */
@RunWith(RobolectricTestRunner::class)
class PhoneBootClockTest {
    private val settings = (RuntimeEnvironment.getApplication() as Context).contentResolver
    private val clock = PhoneBootClock(settings)

    @Test
    fun aCountThatIsMissingIsNotKnown() {
        assertNull(clock.bootCount())
    }

    @Test
    fun theCountIsThatOfTheSetting() {
        listOf(1, 12).forEach {
            Settings.Global.putInt(settings, BOOT_COUNT, it)
            assertEquals(it, PhoneBootClock(settings).bootCount())
        }
    }

    /** It cannot change within a process. */
    @Test
    fun aKnownCountIsNotAskedForAgain() {
        Settings.Global.putInt(settings, BOOT_COUNT, 7)
        assertEquals(7, clock.bootCount())

        Settings.Global.putInt(settings, BOOT_COUNT, 8)

        assertEquals(7, clock.bootCount())
    }

    @Test
    fun aCountThatWasNotKnownIsAskedForAgain() {
        assertNull(clock.bootCount())

        Settings.Global.putInt(settings, BOOT_COUNT, 3)

        assertEquals(3, clock.bootCount())
    }

    /** Android counts from 1. */
    @Test
    fun whatIsNoCountIsNotKnown() {
        listOf("0", "-1", "", "many").forEach {
            Settings.Global.putString(settings, BOOT_COUNT, it)
            assertNull(it, clock.bootCount())
        }
    }
}
