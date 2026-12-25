package org.norviq.core.analytics.sinks

/** One statistics service. Calls come one at a time, on a background thread, and [start] comes first. */
internal interface AnalyticsSink {
    /** For the log. */
    val name: String

    /** What this service may be told. The rest never reaches it. */
    val accepts: Accepts

    fun start()

    fun track(event: String, properties: Map<String, Any>) = Unit

    fun identify(userId: String) = Unit

    /** Forgets the user, whom an earlier run of the app may have left behind. */
    fun reset() = Unit
}

/** What a service may be told: nothing, unless its sink says otherwise. */
internal class Accepts(
    val event: (String) -> Boolean = { false },
    val properties: Boolean = false,
    val identity: Boolean = false
)
