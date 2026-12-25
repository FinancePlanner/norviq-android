package org.norviq.core.analytics

import org.junit.Assert.assertEquals
import org.junit.Test

class AnalyticsKeysTest {
    @Test
    fun printingTheKeysDoesNotGiveThemAway() {
        val keys = AnalyticsKeys("dsn", "posthog", "")

        assertEquals("AnalyticsKeys(Sentry, PostHog)", keys.toString())
    }
}
