package org.norviq.core.data.security

import android.os.SystemClock
import androidx.test.platform.app.InstrumentationRegistry
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Only a real Android counts its starts. An app that may not read them would be locked at every start. */
class PhoneBootClockOnDeviceTest {
    private val settings = InstrumentationRegistry.getInstrumentation().targetContext.contentResolver
    private val clock = PhoneBootClock(settings)

    @Test
    fun androidSaysHowOftenItWasStarted() {
        val count = clock.bootCount()

        assertNotNull("It does not say", count)
        // Another one, which has nothing kept and has to ask again.
        assertEquals("And says it again", count, PhoneBootClock(settings).bootCount())
    }

    @Test
    fun theTimeSinceTheStartGoesOn() {
        val before = clock.sinceBoot()
        SystemClock.sleep(20)

        assertTrue(before > Duration.ZERO)
        assertTrue(clock.sinceBoot() - before >= 20.milliseconds)
    }
}
