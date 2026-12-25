package org.norviq.core.analytics

import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import org.norviq.core.analytics.sinks.AnalyticsSink

private const val MAX_WAITING = 100
private const val MAX_TEXT_LENGTH = 200

/**
 * Tells each of [sinks] what it accepts, one call at a time and in order, on [dispatcher]. One that fails is written
 * to [log] by the class of its error and bothers nobody else.
 */
internal class CompositeAnalytics(
    private val sinks: List<AnalyticsSink>,
    private val crashReporter: CrashReporter,
    dispatcher: CoroutineDispatcher,
    private val log: (String) -> Unit
) : Analytics {
    private val scope = CoroutineScope(dispatcher.limitedParallelism(1))
    private val lock = Any()

    /** Calls made before [start], and null from then on. */
    private var waiting: ArrayDeque<Call>? = ArrayDeque()

    /** The sinks that did start. Only touched on [scope]. */
    private var running = emptyList<AnalyticsSink>()

    override fun start() {
        synchronized(lock) {
            waiting?.let { calls ->
                waiting = null
                scope.launch { running = sinks.filter { attempt(it.name, log) { it.start() } } }
                calls.forEach(::send)
            }
        }
    }

    override fun track(event: String, properties: Map<String, Any?>) {
        val plain = properties.plainValues()
        call(Call.Track { if (it.accepts.event(event)) it.track(event, it.allowed(plain)) })
    }

    override fun identify(userId: String) {
        if (!userId.isUuid()) return log("identify: not a UUID")
        call(Call.Identify { if (it.accepts.identity) it.identify(userId) })
    }

    override fun reset() {
        attempt("crash reporter", log) { crashReporter.setUser(null) }
        synchronized(lock) {
            waiting?.clear()
            call(Call.Reset)
        }
    }

    private fun call(call: Call): Unit = synchronized(lock) {
        val calls = waiting
        when {
            calls == null -> send(call)

            calls.size < MAX_WAITING -> calls += call

            // Without its user everything after it would belong to nobody, or to the one before.
            call is Call.Identify -> calls[calls.lastIndex] = call
        }
    }

    /** Under [lock], so that calls are launched, and with one at a time also made, in the order they came. */
    private fun send(call: Call) {
        scope.launch { running.forEach { sink -> attempt(sink.name, log) { call.tell(sink) } } }
    }

    private sealed class Call(val tell: (AnalyticsSink) -> Unit) {
        class Track(tell: (AnalyticsSink) -> Unit) : Call(tell)

        class Identify(tell: (AnalyticsSink) -> Unit) : Call(tell)

        object Reset : Call(AnalyticsSink::reset)
    }
}

private fun AnalyticsSink.allowed(properties: Map<String, Any>) = if (accepts.properties) properties else emptyMap()

/** Drops whatever could be free text, or an object with who knows what in it. */
private fun Map<String, Any?>.plainValues(): Map<String, Any> = buildMap {
    this@plainValues.forEach { (name, value) ->
        val plain =
            when (value) {
                is String -> value.length <= MAX_TEXT_LENGTH
                is Number -> value.toDouble().isFinite()
                else -> value is Boolean
            }
        if (plain && value != null) put(name, value)
    }
}
