package org.norviq.core.analytics

import org.norviq.core.analytics.sinks.Accepts
import org.norviq.core.analytics.sinks.AnalyticsSink

internal const val ALICE = "0f8fad5b-d9cb-469f-a165-70867728950e"

/** As it is sent, so that one person is the same on both apps: iOS writes a UUID in capitals. */
internal const val ALICE_UPPER = "0F8FAD5B-D9CB-469F-A165-70867728950E"
internal const val BOB = "7C9E6679-7425-40DE-944B-E07FC1F90AE7"

internal val EVERYTHING = Accepts(event = { true }, properties = true, lists = true, identity = true)

/** Writes down what reaches it. [failsOn] names the calls that throw instead. */
internal class RecordingSink(
    override val name: String = "recording",
    override val accepts: Accepts = EVERYTHING,
    private val failsOn: Set<String> = emptySet(),
    private val failure: () -> Throwable = { IllegalStateException("secret 1234.56") }
) : AnalyticsSink {
    val calls = mutableListOf<String>()

    override fun start(signedOut: Boolean) = record("start", if (signedOut) "signed out" else null)

    override fun track(event: String, properties: Map<String, Any>) =
        record("track", if (properties.isEmpty()) event else "$event $properties")

    override fun identify(userId: String) = record("identify", userId)

    override fun reset() = record("reset")

    private fun record(call: String, detail: String? = null) {
        calls += listOfNotNull(call, detail).joinToString(" ")
        if (call in failsOn) throw failure()
    }
}

/** Writes down what reaches it. */
internal class RecordingCrashReporter : CrashReporter {
    val calls = mutableListOf<String>()

    override fun start() {
        calls += "start"
    }

    override fun setUser(userId: String?): Boolean {
        calls += "user $userId"
        return true
    }

    override fun record(throwable: Throwable) {
        calls += "record ${throwable.javaClass.simpleName}"
    }

    override fun breadcrumb(message: String) {
        calls += "breadcrumb $message"
    }
}
