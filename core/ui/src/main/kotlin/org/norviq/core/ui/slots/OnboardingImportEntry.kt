package org.norviq.core.ui.slots

import androidx.compose.runtime.Composable

/** What can be brought in during setting up, in the order of the menu. */
enum class OnboardingImportKind { STOCKS, CRYPTO, EXPENSES }

/** One way of bringing something in. A later stage binds it `@IntoSet`; the menu lists what is bound. */
interface OnboardingImportEntry {
    val kind: OnboardingImportKind

    /** Its screens. [onDone] after something was brought in, [onBack] to the menu. */
    @Composable
    fun Content(onDone: () -> Unit, onBack: () -> Unit, onSignOut: () -> Unit)
}
