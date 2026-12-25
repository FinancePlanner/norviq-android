package org.norviq.core.analytics

import com.telemetrydeck.sdk.TelemetryDeck
import io.sentry.Sentry
import java.util.Optional
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.norviq.core.common.DefaultDispatcherProvider
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment

private val ALL_KEYS =
    AnalyticsKeys(
        sentryDsn = "https://dummy@localhost/1",
        postHogKey = "dummy",
        amplitudeKey = "dummy",
        telemetryDeckAppId = "00000000-0000-4000-8000-000000000000"
    )
private val NO_KEYS = AnalyticsKeys(null, null, null, null)
private val BLANK_KEYS = AnalyticsKeys("", " ", "\n", "\t")

@RunWith(RobolectricTestRunner::class)
class AnalyticsModuleTest {
    private val context = RuntimeEnvironment.getApplication()

    private fun factory(keys: AnalyticsKeys, buildType: String, inDebug: Boolean? = null) =
        AnalyticsModule.factory(context, keys, buildType, Optional.ofNullable(inDebug))

    private fun crashReporter(keys: AnalyticsKeys, buildType: String, inDebug: Boolean? = null) =
        AnalyticsModule.crashReporter(factory(keys, buildType, inDebug))

    private fun analytics(
        keys: AnalyticsKeys,
        buildType: String,
        inDebug: Boolean? = null,
        reporter: CrashReporter = crashReporter(keys, buildType, inDebug)
    ) = AnalyticsModule.analytics(factory(keys, buildType, inDebug), reporter, DefaultDispatcherProvider())

    private fun services(keys: AnalyticsKeys, buildType: String) = factory(keys, buildType).sinks().map { it.name }

    /** Making the objects starts nothing: that takes a call to `start()`, which no test here makes. */
    @After
    fun noSdkWasStarted() {
        assertFalse(Sentry.isEnabled())
        assertNull(TelemetryDeck.getInstance())
    }

    @Test
    fun withoutKeysNothingIsReported() {
        listOf(NO_KEYS, BLANK_KEYS).forEach { keys ->
            assertSame(NoOpCrashReporter, crashReporter(keys, "release"))
            assertSame(NoOpAnalytics, analytics(keys, "release"))
        }
    }

    @Test
    fun betaAndReleaseReportWithTheKeysTheyHave() {
        listOf("beta", "release").forEach { buildType ->
            assertEquals(listOf("PostHog", "Amplitude", "TelemetryDeck"), services(ALL_KEYS, buildType))
            assertTrue(crashReporter(ALL_KEYS, buildType) is SentryCrashReporter)
            assertTrue(analytics(ALL_KEYS, buildType) is CompositeAnalytics)
        }
        assertEquals(listOf("Amplitude"), services(BLANK_KEYS.copy(amplitudeKey = "dummy"), "release"))
        assertEquals(listOf("PostHog"), services(BLANK_KEYS.copy(postHogKey = "dummy"), "release"))
        assertEquals(
            listOf("TelemetryDeck"),
            services(BLANK_KEYS.copy(telemetryDeckAppId = ALL_KEYS.telemetryDeckAppId), "release")
        )
    }

    @Test
    fun debugReportsNothingWhateverTheKeysSay() {
        listOf(null, false).forEach { inDebug ->
            assertSame(NoOpCrashReporter, crashReporter(ALL_KEYS, "debug", inDebug))
            assertSame(NoOpAnalytics, analytics(ALL_KEYS, "debug", inDebug))
        }
    }

    @Test
    fun debugReportsWhenAskedByHand() {
        assertTrue(crashReporter(ALL_KEYS, "debug", inDebug = true) is SentryCrashReporter)
        assertTrue(analytics(ALL_KEYS, "debug", inDebug = true) is CompositeAnalytics)
        assertSame(NoOpAnalytics, analytics(NO_KEYS, "debug", inDebug = true))
    }

    @Test
    fun aBuildTypeNobodyDecidedOnReportsNothing() {
        assertSame(NoOpCrashReporter, crashReporter(ALL_KEYS, "benchmark"))
        assertSame(NoOpAnalytics, analytics(ALL_KEYS, "benchmark"))
    }

    /** Signing out goes through [Analytics.reset] alone. */
    @Test
    fun withCrashReportsAloneSigningOutStillClearsTheUser() {
        val keys = ALL_KEYS.copy(postHogKey = null, amplitudeKey = null, telemetryDeckAppId = null)
        val reporter = RecordingCrashReporter()

        analytics(keys, "release", reporter = reporter).reset()

        assertEquals(listOf("user null"), reporter.calls)
    }
}
