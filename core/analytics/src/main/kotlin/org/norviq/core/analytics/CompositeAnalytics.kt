package org.norviq.core.analytics

import java.math.BigDecimal
import java.math.BigInteger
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

    /** Also held while the crash reporter is told, or two calls at once could leave it with another user. */
    private val lock = Any()

    /** Calls made before [start], and null from then on. */
    private var waiting: ArrayDeque<Call>? = ArrayDeque()

    /** Set if the user of an earlier run signed out before [start]. */
    private var signedOut: Call.Reset? = null

    /** The sinks that did start. Only touched on [scope]. */
    private var running = emptyList<AnalyticsSink>()

    override fun start() {
        synchronized(lock) {
            waiting?.let { calls ->
                waiting = null
                val signedOut = signedOut
                scope.launch {
                    running = sinks.filter { attempt(it.name, log) { it.start(signedOut != null) } }
                    if (running.size == sinks.size) signedOut?.done()
                }
                calls.forEach(::send)
            }
        }
    }

    override fun track(event: String, properties: Map<String, Any?>) {
        val plain = properties.plainValues()
        call(Call.Track { if (it.accepts.event(event)) it.track(event, it.allowed(plain)) })
    }

    override fun identify(userId: String) {
        val id = userId.asUserId() ?: return log("identify: not a UUID")
        synchronized(lock) {
            tellCrashReporter(id)
            call(Call.Identify { if (it.accepts.identity) it.identify(id) })
        }
    }

    override fun reset(onForgotten: () -> Unit) {
        synchronized(lock) {
            val reset = Call.Reset(if (tellCrashReporter(null)) onForgotten else ({}))
            val calls = waiting
            if (calls == null) {
                send(reset)
            } else {
                calls.clear()
                signedOut = reset
            }
        }
    }

    /** False if that did not work. The other services are told all the same. */
    private fun tellCrashReporter(userId: String?): Boolean {
        var hasWorked = false
        attempt("crash reporter", log) { hasWorked = crashReporter.setUser(userId) }
        return hasWorked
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
        scope.launch {
            val failed = running.count { sink -> !attempt(sink.name, log) { call.tell(sink) } }
            // One that never started has not been told either.
            if (failed == 0 && running.size == sinks.size) call.done()
        }
    }

    /** [done] is called once every sink was told. */
    private sealed class Call(val tell: (AnalyticsSink) -> Unit, val done: () -> Unit = {}) {
        class Track(tell: (AnalyticsSink) -> Unit) : Call(tell)

        class Identify(tell: (AnalyticsSink) -> Unit) : Call(tell)

        class Reset(onForgotten: () -> Unit) : Call(AnalyticsSink::reset, onForgotten)
    }
}

private fun AnalyticsSink.allowed(properties: Map<String, Any>) = when {
    !accepts.properties -> emptyMap()
    accepts.lists -> properties
    else -> properties.filterValues { it !is List<*> }
}

/** Drops whatever could be free text, or an object with who knows what in it. */
private fun Map<String, Any?>.plainValues(): Map<String, Any> = buildMap {
    this@plainValues.forEach { (name, value) ->
        // A copy: the call may wait, and the list is still the caller's.
        val own = if (value is List<*>) value.toList() else value
        val plain =
            when (own) {
                is String -> own.isShort()

                // An amount, wherever this app holds one.
                is BigDecimal, is BigInteger -> false

                is Number -> own.toDouble().isFinite()

                // Whole or not at all: a part of a list would say something else.
                is List<*> -> own.all { it is String && it.isShort() }

                else -> own is Boolean
            }
        if (plain && own != null) put(name, own)
    }
}

private fun String.isShort() = length <= MAX_TEXT_LENGTH
