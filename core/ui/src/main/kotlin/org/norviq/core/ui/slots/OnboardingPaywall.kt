package org.norviq.core.ui.slots

import androidx.compose.runtime.Composable

/** The paywall after the first sign-in. The app binds a stand-in until stage 2 has subscriptions. */
interface OnboardingPaywall {
    /** [onComplete] is called with true after a purchase, and with false if the user goes on without one. */
    @Composable
    fun Content(onComplete: (purchased: Boolean) -> Unit)
}
