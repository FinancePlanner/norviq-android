package org.norviq.core.analytics

import io.sentry.Breadcrumb
import io.sentry.KeyValueCollectionBehavior
import io.sentry.Sentry
import io.sentry.SentryBaseEvent
import io.sentry.SentryEvent
import io.sentry.SentryOptions
import io.sentry.android.core.SentryAndroidOptions
import io.sentry.protocol.SentryTransaction
import io.sentry.protocol.User
import java.net.MalformedURLException
import java.net.URISyntaxException
import java.text.ParseException
import java.time.format.DateTimeParseException
import java.util.Collections
import java.util.IdentityHashMap
import kotlinx.serialization.SerializationException
import org.norviq.core.common.SafeToReport

private const val TRACES_SAMPLE_RATE = 0.2

/** Tags of the SDK: whether the app came from a shop, and from which. */
private val INSTALLATION = setOf("isSideLoaded", "installerStore")

/**
 * What crash reports collect and what is cut from them before they leave the phone. Every switch that collects
 * something is set here, whatever its default is today.
 *
 * One is left out: after a crash in the first 2 seconds, the next launch waits up to 5 seconds for that report. The SDK
 * keeps the setter to itself, and no other report is wanted more.
 */
internal class SentrySettings(private val dsn: String, private val buildType: String) :
    Sentry.OptionsConfiguration<SentryAndroidOptions> {
    override fun configure(options: SentryAndroidOptions) {
        // The SDK swallows what this function throws. Half configured, it must not start.
        options.isEnabled = false
        options.setBeforeSend { event, _ -> event.clean() }
        options.setBeforeSendTransaction { trace, _ -> trace.clean() }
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
        isEnableNdkAppHangTracking = false
        isMemoryLimiterEnabled = false
        isReportHistoricalMemoryLimiterExits = false
        isAnrReportInDebug = false
        isEnableAppStartProfiling = false
        maxRequestBodySize = SentryOptions.RequestSize.NONE
        isEnableDatabaseTransactionTracing = false
        isEnableCacheTracing = false
        isEnableQueueTracing = false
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

/**
 * Null when the name holds what must not leave: it cannot be changed, and the envelope around the trace repeats it. A
 * span whose text would have to change is left out for the same reason.
 */
private fun SentryTransaction.clean(): SentryTransaction? {
    if (!transaction.isClean()) return null
    spans.removeAll { !it.description.isClean() }
    spans.forEach { span ->
        span.data = span.data?.cleanValues(emptyMap())
        span.tags.replaceAll { _, value -> scrubbed(value) }
    }
    contexts.trace?.apply {
        description = description?.let(::scrubbed)
        tags.replaceAll { _, value -> scrubbed(value) }
        val clean = data.cleanValues(emptyMap())
        data.keys.toList().forEach { setData(it, clean[it]) }
    }
    cleanBase(emptyMap())
    return this
}

private fun String?.isClean() = this == null || scrubbed(this) == this

private fun SentryBaseEvent.cleanBase(quotes: Map<String, String>) {
    // Without a user the SDK puts the ID of the installation here, which is no UUID.
    user = user?.id?.asUserId()?.let { User().apply { id = it } }
    // Three ways to tell one phone from all others, whoever uses it.
    contexts.device?.apply {
        id = null
        name = null
        bootTime = null
    }
    contexts.app?.permissions = null
    request = null
    serverName = null
    tags = tags?.minus(INSTALLATION)?.mapValues { (_, value) -> value.clean(quotes) }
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
 * The messages in this error, its causes and its suppressed errors that must not be repeated, each with what takes its
 * place. Longest first, for one may hold another.
 */
private fun Throwable.quotes(): Map<String, String> {
    val seen = Collections.newSetFromMap(IdentityHashMap<Throwable, Boolean>())
    val next = ArrayDeque(listOf(this))
    while (next.isNotEmpty()) {
        val error = next.removeFirst()
        if (seen.add(error)) next += listOfNotNull(error.cause) + error.suppressed
    }
    return seen
        .mapNotNull { error ->
            val message = error.message?.ifEmpty { null }
            val instead = error.insteadOfItsMessage()
            if (message == null || instead == null) null else message to instead
        }
        .sortedByDescending { (message, _) -> message.length }
        .toMap()
}

/** Null if the message can be told, once cleaned. The errors named by their class quote what they could not read. */
private fun Throwable.insteadOfItsMessage(): String? = when (this) {
    is SafeToReport -> report

    is SerializationException,
    is NumberFormatException,
    is DateTimeParseException,
    is ParseException,
    is URISyntaxException,
    is MalformedURLException -> javaClass.name

    else -> null
}
