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
     * Records [event]. Of its [properties] only finite numbers, booleans, strings of up to 200 characters and lists of
     * such strings are sent. A list with anything else in it is left out whole, and only PostHog gets lists.
     * A `BigDecimal` or `BigInteger` is an amount here, and is left out. One held as a Double looks like any other
     * number: keeping it out is up to the caller.
     */
    fun track(event: String, properties: Map<String, Any?> = emptyMap())

    /**
     * Ties what follows to the user with this UUID, here and in the [CrashReporter]: signing in takes this one call.
     * Anything else, such as an email, is refused.
     */
    fun identify(userId: String)

    /**
     * Signs the user out here and in the [CrashReporter]. Calls still waiting for [start] were theirs, and are dropped.
     * It is for the moment somebody signs out, not for every launch without a user: each time, the services take the
     * phone for a new one.
     *
     * [onForgotten] is called, on any thread, once all of them have let go of the user, which is after [start]. If one
     * failed, or the process ended before, it never is. Whoever opens the app next could then go on as that user, so
     * [reset] has to be called again at the next launch.
     */
    fun reset(onForgotten: () -> Unit = {})
}
