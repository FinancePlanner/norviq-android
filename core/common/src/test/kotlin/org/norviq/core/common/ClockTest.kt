package org.norviq.core.common

import java.time.Instant
import org.junit.Assert.assertTrue
import org.junit.Test

class ClockTest {
    @Test
    fun systemNowProviderReadsTheCurrentTime() {
        val before = Instant.now()
        val now = SystemNowProvider().now()
        val after = Instant.now()

        assertTrue("$before <= $now <= $after", now in before..after)
    }
}
