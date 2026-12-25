package org.norviq.core.analytics

/**
 * Usage statistics. What may leave the phone: event names, tickers, enum-like values and counts. Never an amount, a
 * quantity, an email, a name, a token, a note or free text.
 *
 * A new event reaches PostHog alone. Another service gets it only once its sink says so, and that is the owner's call:
 * the privacy page describes what each one is told.
 */
interface Analytics {
    /**
     * Starts the services, in the background. The shell calls it once, after the first frame. What was called before
     * is kept, up to 100 calls, and sent in order.
     */
    fun start()

    /**
     * Records [event]. Of its [properties] only finite numbers, booleans and strings of up to 200 characters are sent.
     */
    fun track(event: String, properties: Map<String, Any?> = emptyMap())

    /** Ties what follows to the user with this UUID. Anything else, such as an email, is refused. */
    fun identify(userId: String)

    /**
     * Signs the user out here and in the [CrashReporter]. Calls still waiting for [start] were theirs, and are dropped.
     */
    fun reset()
}
