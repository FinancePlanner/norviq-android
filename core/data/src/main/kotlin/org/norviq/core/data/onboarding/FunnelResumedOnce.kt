package org.norviq.core.data.onboarding

import java.util.concurrent.atomic.AtomicBoolean
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Lets `onboarding_funnel_resumed` be sent at most once in the life of the process, however often the state is read
 * again: at sign-in, on coming back to the app, after a refresh of the token.
 */
@Singleton
class FunnelResumedOnce @Inject constructor() {
    private val taken = AtomicBoolean()

    /** True the first time only. */
    fun take(): Boolean = taken.compareAndSet(false, true)
}
