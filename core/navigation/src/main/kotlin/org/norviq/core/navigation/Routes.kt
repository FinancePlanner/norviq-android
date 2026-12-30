package org.norviq.core.navigation

import androidx.annotation.StringRes
import kotlinx.serialization.Serializable
import org.norviq.core.ui.R

/** A screen that opens inside a tab, from a hub or a link. */
enum class AppDestination(@StringRes val title: Int) {
    // More
    MARKETS(R.string.markets),
    ECONOMY(R.string.economy),
    INSIGHTS(R.string.insights),
    REPORTS(R.string.reports),
    CHART_BUILDER(R.string.chart_builder_209d0e),
    FRIENDS(R.string.friends),
    GROUPS(R.string.groups),
    BOARDS(R.string.boards),
    SETTINGS(R.string.settings),
    BROKERS(R.string.brokers_and_imports),

    /** No hub has it: only the security section of the settings leads there. */
    SECURITY_CODE(R.string.security_code),

    // Plan
    GOALS(R.string.goals),
    NET_WORTH_FORECAST(R.string.net_worth_forecast_ff3cd4),
    RETIREMENT(R.string.retirement),
    SCENARIOS(R.string.scenarios),
    SIMULATOR(R.string.simulator),
    GROW(R.string.grow),
    TOOLS(R.string.tools),
    TAX(R.string.tax_strategy),
    TERMINAL_SIZING(R.string.terminal_sizing),

    // Wealth
    CRYPTO(R.string.crypto),

    // Today
    NOTIFICATIONS(R.string.notifications)
}

/** What is in the stack of a tab. */
@Serializable
sealed interface NorviqRoute {
    /**
     * Finds again what the screen has saved, also in the next process. A text, because an enum has another hash there,
     * and unlike any other, also the same screen when it was open before.
     */
    val key: String

    @Serializable
    data class Root(val tab: AppTab) : NorviqRoute {
        override val key: String get() = "root ${tab.name}"
    }

    @Serializable
    data class Destination(
        val destination: AppDestination,
        /** Another one every time a screen is opened. The one that was left can still be fading out. */
        val visit: Int
    ) : NorviqRoute {
        override val key: String get() = "destination ${destination.name} $visit"
    }
}
