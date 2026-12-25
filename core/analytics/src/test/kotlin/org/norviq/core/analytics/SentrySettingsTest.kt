package org.norviq.core.analytics

import io.mockk.every
import io.mockk.spyk
import io.sentry.KeyValueCollectionBehavior
import io.sentry.SentryOptions
import io.sentry.android.core.SentryAndroidOptions
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class SentrySettingsTest {
    private fun options(buildType: String = "beta") = SentryAndroidOptions().apply {
        // What the SDK put there before it asks for the settings.
        distinctId = "0123456789abcdef0123456789abcdef"
        release = "org.norviq.android@0.1.0+1"
        whateverALaterVersionTurnsOn()
        SentrySettings("https://dummy@localhost/1", buildType).configure(this)
    }

    /** These are off by default today, so that without this a missing line would go unnoticed. */
    private fun SentryAndroidOptions.whateverALaterVersionTurnsOn() {
        isEnableNdkAppHangTracking = true
        isMemoryLimiterEnabled = true
        isReportHistoricalMemoryLimiterExits = true
        isAnrReportInDebug = true
        isEnableAppStartProfiling = true
        maxRequestBodySize = SentryOptions.RequestSize.ALWAYS
        isEnableDatabaseTransactionTracing = true
        isEnableCacheTracing = true
        isEnableQueueTracing = true
    }

    @Test
    fun crashesAreReportedUnderTheBuildType() {
        val options = options()

        assertEquals("https://dummy@localhost/1", options.dsn)
        assertTrue(options.isEnabled)
        assertEquals("beta", options.environment)
        assertEquals("release", options("release").environment)
        assertEquals("the version of the installed app", "org.norviq.android@0.1.0+1", options.release)
        assertEquals(0.2, options.tracesSampleRate)
        assertTrue("ANR", options.isAnrEnabled)
        assertTrue("crashes", options.isEnableUncaughtExceptionHandler)
        assertTrue("native crashes", options.isEnableNdk)
        assertTrue("crash-free sessions", options.isEnableAutoSessionTracking)
        assertNotNull(options.beforeSend)
        assertNotNull(options.beforeSendTransaction)
        assertNotNull(options.beforeBreadcrumb)
    }

    @Test
    fun nothingIsTakenFromTheScreen() {
        val options = options()

        assertFalse("screenshot", options.isAttachScreenshot)
        assertFalse("view hierarchy", options.isAttachViewHierarchy)
        assertNull("replay", options.sessionReplay.sessionSampleRate)
        assertNull("replay of errors", options.sessionReplay.onErrorSampleRate)
        assertFalse("bodies in a replay", options.sessionReplay.isNetworkCaptureBodies)
        assertFalse("taps", options.isEnableUserInteractionBreadcrumbs)
        assertFalse("traces of taps", options.isEnableUserInteractionTracing)
        assertFalse("feedback form", options.feedbackOptions.isUseShakeGesture)
    }

    @Suppress("DEPRECATION") // sendDefaultPii, as in SentrySettings.
    @Test
    fun nothingPersonalIsAddedByDefault() {
        val options = options()

        assertFalse(options.isSendDefaultPii)
        assertNull("the ID of this installation", options.distinctId)
        assertFalse("host name", options.isAttachServerName)
        val collected = options.dataCollectionResolver
        assertFalse("user, IP address", collected.isUserInfo)
        assertFalse("SQL", collected.isDatabaseQueryData)
        assertFalse("files", collected.isFilePaths)
        assertFalse("GraphQL", collected.isGraphqlDocument)
        assertFalse("GraphQL variables", collected.isGraphqlVariables)
        assertFalse(collected.isIncomingRequestBody)
        assertFalse(collected.isOutgoingRequestBody)
        assertFalse(collected.isIncomingResponseBody)
        assertFalse(collected.isOutgoingResponseBody)
        listOf(
            collected.cookies,
            collected.urlQueryParams,
            collected.httpRequestHeaders,
            collected.httpResponseHeaders
        ).forEach { assertEquals(KeyValueCollectionBehavior.off(), it) }
    }

    @Test
    fun nothingElseIsCollected() {
        val options = options()

        assertFalse("logs", options.logs.isEnabled)
        assertFalse("metrics", options.metrics.isEnabled)
        assertNull("profiles", options.profilesSampleRate)
        assertNull("profile sessions", options.profileSessionSampleRate)
        assertFalse("profile of the launch", options.isStartProfilerOnAppStart)
        assertNull("profile of an ANR", options.anrProfilingSampleRate)
        assertFalse("root", options.isEnableRootCheck)
        assertFalse("battery, storage", options.isCollectAdditionalContext)
        assertFalse("SD card", options.isCollectExternalStorageContext)
        assertFalse("system events", options.isEnableSystemEventBreadcrumbs)
        assertFalse("their details", options.isEnableSystemEventBreadcrumbsExtras)
        assertFalse("network", options.isEnableNetworkEventBreadcrumbs)
        assertFalse("other threads", options.isAttachThreads)
        assertFalse("thread dump", options.isAttachAnrThreadDump)
        assertFalse("tombstone", options.isTombstoneEnabled)
        assertFalse("raw tombstone", options.isAttachRawTombstone)
        assertFalse("ANRs from before", options.isReportHistoricalAnrs)
        assertFalse("tombstones from before", options.isReportHistoricalTombstones)
        assertFalse("another tool on this machine", options.isEnableSpotlight)
        assertFalse("settings from a file", options.isEnableExternalConfiguration)
        assertFalse("its own log", options.isDebug)
        assertFalse("hangs in native code", options.isEnableNdkAppHangTracking)
        assertFalse("memory limits", options.isMemoryLimiterEnabled)
        assertFalse("memory limits from before", options.isReportHistoricalMemoryLimiterExits)
        assertFalse("ANRs under a debugger", options.isAnrReportInDebug)
        assertEquals("bodies", SentryOptions.RequestSize.NONE, options.maxRequestBodySize)
        assertFalse("traces of the database", options.isEnableDatabaseTransactionTracing)
        assertFalse("traces of caches", options.isEnableCacheTracing)
        assertFalse("traces of queues", options.isEnableQueueTracing)
    }

    /** The SDK says no as long as nothing else is profiled, whatever this switch is. */
    @Test
    fun theStartIsNotProfiledEvenIfSomethingElseIs() {
        val options = options().apply { profilesSampleRate = 1.0 }

        assertFalse(options.isEnableAppStartProfiling)
    }

    @Test
    fun noServerGetsTraceHeaders() {
        val options = options()

        assertEquals(emptyList<String>(), options.tracePropagationTargets)
        assertFalse(options.isPropagateTraceparent)
    }

    /** The SDK swallows what this throws and would go on with half of the settings. */
    @Test
    fun ifTheSettingsFailTheSdkStaysOff() {
        val options =
            spyk(SentryAndroidOptions()) { every { isAttachScreenshot = any() } throws NoSuchMethodError("x") }

        runCatching { SentrySettings("https://dummy@localhost/1", "beta").configure(options) }

        assertFalse(options.isEnabled)
    }
}
