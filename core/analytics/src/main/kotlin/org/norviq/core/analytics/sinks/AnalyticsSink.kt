package org.norviq.core.analytics.sinks

/** One statistics service. Calls come one at a time, on a background thread, and [start] comes first. */
internal interface AnalyticsSink {
    /** For the log. */
    val name: String

    /** What this service may be told. The rest never reaches it. */
    val accepts: Accepts

    /** With [signedOut], somebody signed out since the last run: nothing may leave under their identity any more. */
    fun start(signedOut: Boolean)

    fun track(event: String, properties: Map<String, Any>) = Unit

    fun identify(userId: String) = Unit

    /** Forgets the user, and throws if that failed. Once it returns, the next launch does not know them either. */
    fun reset() = Unit
}

/** What a service may be told: nothing, unless its sink says otherwise. */
internal class Accepts(
    val event: (String) -> Boolean = { false },
    val properties: Boolean = false,
    /** Whether a property may also be a list of strings. Without it a list is left out. */
    val lists: Boolean = false,
    val identity: Boolean = false
)
