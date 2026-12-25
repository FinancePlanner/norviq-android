package org.norviq.core.analytics

import android.content.Context
import io.sentry.android.core.SentryAndroid
import kotlinx.coroutines.CoroutineDispatcher
import org.norviq.core.analytics.sinks.AmplitudeSink
import org.norviq.core.analytics.sinks.AnalyticsSink
import org.norviq.core.analytics.sinks.PostHogSink
import org.norviq.core.analytics.sinks.TelemetryDeckSink

/** The build types that report. Any other one, such as a new one for benchmarks, has to be decided on first. */
private val REPORTING_BUILD_TYPES = setOf("beta", "release")

/**
 * Picks the services of this build: those with a key, in a build type that reports, or in a debug build once somebody
 * asked for it with [inDebug]. Making them starts none.
 */
internal class AnalyticsFactory(
    private val context: Context,
    private val keys: AnalyticsKeys,
    private val buildType: String,
    inDebug: Boolean,
    private val log: (String) -> Unit
) {
    private val reports = buildType in REPORTING_BUILD_TYPES || (buildType == "debug" && inDebug)

    fun crashReporter(): CrashReporter = keys.sentryDsn.used()?.let { dsn ->
        SentryCrashReporter(SentrySettings(dsn, buildType), log, init = { SentryAndroid.init(context, it) })
    } ?: NoOpCrashReporter

    fun sinks(): List<AnalyticsSink> = listOfNotNull(
        keys.postHogKey.used()?.let { PostHogSink(context, it) },
        keys.amplitudeKey.used()?.let { AmplitudeSink(context, it) },
        keys.telemetryDeckAppId.used()?.let { TelemetryDeckSink(context, it, log) }
    )

    /** Also without any sink, `reset` has to reach a [crashReporter] that reports. */
    fun analytics(crashReporter: CrashReporter, dispatcher: CoroutineDispatcher): Analytics {
        val sinks = sinks()
        val nothingToDo = sinks.isEmpty() && crashReporter === NoOpCrashReporter
        return if (nothingToDo) NoOpAnalytics else CompositeAnalytics(sinks, crashReporter, dispatcher, log)
    }

    private fun String?.used() = this?.trim()?.takeIf { reports && it.isNotEmpty() }
}
