package org.norviq.core.analytics

import io.sentry.Breadcrumb
import io.sentry.KeyValueCollectionBehavior
import io.sentry.Sentry
import io.sentry.SentryBaseEvent
import io.sentry.SentryEvent
import io.sentry.android.core.SentryAndroidOptions
import io.sentry.protocol.User
import java.time.format.DateTimeParseException
import java.util.Collections
import java.util.IdentityHashMap
import kotlinx.serialization.SerializationException

private const val TRACES_SAMPLE_RATE = 0.2

/**
 * What crash reports collect and what is cut from them before they leave the phone. Every switch that collects
 * something is set here, whatever its default is today.
 */
internal class SentrySettings(private val dsn: String, private val buildType: String) :
    Sentry.OptionsConfiguration<SentryAndroidOptions> {
    override fun configure(options: SentryAndroidOptions) {
        // The SDK swallows what this function throws. Half configured, it must not start.
        options.isEnabled = false
        options.setBeforeSend { event, _ -> event.clean() }
        options.setBeforeSendTransaction { trace, _ -> trace.apply { cleanBase(emptyMap()) } }
        options.setBeforeBreadcrumb { crumb, _ -> crumb.clean() }
        options.nothingPersonal()
        options.nothingFromTheScreen()
        options.nothingElse()
        options.crashesAndTraces()
        options.isEnabled = true
    }

    private fun SentryAndroidOptions.crashesAndTraces() {
        dsn = this@SentrySettings.dsn
        environment = buildType
        isEnableUncaughtExceptionHandler = true
        isEnableNdk = true
        isAnrEnabled = true
        isEnableAutoSessionTracking = true
        tracesSampleRate = TRACES_SAMPLE_RATE
        // Our API does not read the headers of a trace, and nobody else should get them.
        setTracePropagationTargets(emptyList())
        isPropagateTraceparent = false
    }

    @Suppress("DEPRECATION") // sendDefaultPii: `dataCollection` takes its place, but some of the SDK still asks it.
    private fun SentryAndroidOptions.nothingPersonal() {
        isSendDefaultPii = false
        // The ID of this installation, which would link the accounts used on it.
        distinctId = null
        isAttachServerName = false
        // One of these left alone counts as on as soon as another one is set.
        with(dataCollection) {
            val off = KeyValueCollectionBehavior.off()
            userInfo = false
            databaseQueryData = false
            filePaths = false
            cookies = off
            urlQueryParams = off
            httpBodies = emptySet()
            httpHeaders.request = off
            httpHeaders.response = off
            graphql.document = false
            graphql.variables = false
        }
    }

    private fun SentryAndroidOptions.nothingFromTheScreen() {
        isAttachScreenshot = false
        isAttachViewHierarchy = false
        sessionReplay.sessionSampleRate = null
        sessionReplay.onErrorSampleRate = null
        sessionReplay.isNetworkCaptureBodies = false
        isEnableUserInteractionBreadcrumbs = false
        isEnableUserInteractionTracing = false
        feedbackOptions.isUseShakeGesture = false
    }

    private fun SentryAndroidOptions.nothingElse() {
        logs.isEnabled = false
        metrics.isEnabled = false
        profilesSampleRate = null
        profileSessionSampleRate = null
        isStartProfilerOnAppStart = false
        anrProfilingSampleRate = null
        isEnableRootCheck = false
        isCollectAdditionalContext = false
        isCollectExternalStorageContext = false
        isEnableSystemEventBreadcrumbs = false
        isEnableSystemEventBreadcrumbsExtras = false
        isEnableNetworkEventBreadcrumbs = false
        isAttachThreads = false
        isAttachAnrThreadDump = false
        isTombstoneEnabled = false
        isAttachRawTombstone = false
        isReportHistoricalAnrs = false
        isReportHistoricalTombstones = false
        isEnableSpotlight = false
        isEnableExternalConfiguration = false
        isDebug = false
    }
}

private fun SentryEvent.clean() = apply {
    val quotes = throwable?.quotes().orEmpty()
    exceptions?.forEach { it.value = it.value?.clean(quotes) }
    message?.apply {
        message = message?.clean(quotes)
        formatted = formatted?.clean(quotes)
        params = params?.map { it.clean(quotes) }
    }
    transaction = transaction?.clean(quotes)
    cleanBase(quotes)
}

private fun SentryBaseEvent.cleanBase(quotes: Map<String, String>) {
    // Without a user the SDK puts the ID of the installation here, which is no UUID.
    user = user?.id?.takeIf { it.isUuid() }?.let { User().apply { id = it } }
    // Three ways to tell one phone from all others, whoever uses it.
    contexts.device?.apply {
        id = null
        name = null
        bootTime = null
    }
    request = null
    serverName = null
    tags = tags?.mapValues { (_, value) -> value.clean(quotes) }
    extras = extras?.cleanValues(quotes)
    breadcrumbs?.forEach { it.clean(quotes) }
}

private fun Breadcrumb.clean(quotes: Map<String, String> = emptyMap()) = apply {
    message = message?.clean(quotes)
    val clean = data.cleanValues(quotes)
    data.keys.toList().forEach(::removeData)
    clean.forEach(::setData)
}

/** Objects are left out: nobody can tell what they say. */
private fun Map<String, Any?>.cleanValues(quotes: Map<String, String>): Map<String, Any> = buildMap {
    this@cleanValues.forEach { (key, value) ->
        when (value) {
            is String -> put(key, value.clean(quotes))
            is Number, is Boolean -> put(key, value)
        }
    }
}

private fun String.clean(quotes: Map<String, String>) =
    scrubbed(quotes.entries.fold(this) { text, (message, name) -> text.replace(message, name) })

/**
 * The messages in this error, its causes and its suppressed errors that quote what could not be read, each with the
 * class that takes its place. Longest first, for one may hold another.
 */
private fun Throwable.quotes(): Map<String, String> {
    val seen = Collections.newSetFromMap(IdentityHashMap<Throwable, Boolean>())
    val next = ArrayDeque(listOf(this))
    while (next.isNotEmpty()) {
        val error = next.removeFirst()
        if (seen.add(error)) next += listOfNotNull(error.cause) + error.suppressed
    }
    return seen.filter { it is SerializationException || it is NumberFormatException || it is DateTimeParseException }
        .mapNotNull { error -> error.message?.ifEmpty { null }?.let { it to error.javaClass.name } }
        .sortedByDescending { (message, _) -> message.length }
        .toMap()
}
