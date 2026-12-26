package org.norviq.core.navigation

import org.norviq.core.navigation.NorviqRoute.Destination

/** Something that asks the app to go somewhere: a link, a notification, a card. */
sealed interface NavigationRequest {
    data class Stock(val symbol: String) : NavigationRequest

    data class Portfolio(val automation: String?) : NavigationRequest

    data object Tax : NavigationRequest

    data object Budget : NavigationRequest

    data object ThesisWatch : NavigationRequest

    data class Social(val inviteCode: String?, val section: String?) : NavigationRequest

    data object BoardPost : NavigationRequest

    data object Groups : NavigationRequest

    data object MarketBrief : NavigationRequest

    data object Crypto : NavigationRequest

    data object Reports : NavigationRequest

    data object Insights : NavigationRequest

    data object Settings : NavigationRequest

    data object Goals : NavigationRequest

    /** The targets and the drift of a portfolio, the one of the alert if it is known. */
    data class Rebalancing(val portfolioId: String?) : NavigationRequest
}

/** A tab, and what is open above its root. */
data class NavigationTarget(val tab: AppTab, val path: List<AppDestination>) {
    /**
     * What is above the root once the user has landed here, given what is there now ([current]). Everything else goes.
     * But whoever is inside the target already stays where they are: Groups and Friends open what a link names
     * themselves, and would lose what they have open.
     */
    fun pathReplacing(current: List<NorviqRoute>): List<NorviqRoute> {
        val landing = path.map { Destination(it) }
        return if (landing.isNotEmpty() && current.take(landing.size) == landing) current else landing
    }
}

/** The one place that says where a request leads. What else is in it, such as a symbol to open, is for the caller. */
object NavigationResolver {
    /** Null if the request needs something that is switched off. Groups need the friends as well. */
    fun target(request: NavigationRequest, groupsEnabled: Boolean, socialEnabled: Boolean): NavigationTarget? =
        when (request) {
            is NavigationRequest.Stock,
            is NavigationRequest.Portfolio,
            NavigationRequest.ThesisWatch,
            is NavigationRequest.Rebalancing -> at(AppTab.WEALTH)

            NavigationRequest.Crypto -> at(AppTab.WEALTH, AppDestination.CRYPTO)

            NavigationRequest.Budget -> at(AppTab.MONEY)

            NavigationRequest.Tax -> at(AppTab.PLAN, AppDestination.TAX)

            NavigationRequest.Goals -> at(AppTab.PLAN, AppDestination.GOALS)

            NavigationRequest.MarketBrief -> at(AppTab.TODAY)

            is NavigationRequest.Social -> at(AppTab.MORE, AppDestination.FRIENDS).takeIf { socialEnabled }

            NavigationRequest.Groups ->
                at(AppTab.MORE, AppDestination.GROUPS).takeIf { groupsEnabled && socialEnabled }

            NavigationRequest.BoardPost -> at(AppTab.MORE, AppDestination.BOARDS)

            NavigationRequest.Reports -> at(AppTab.MORE, AppDestination.REPORTS)

            NavigationRequest.Insights -> at(AppTab.MORE, AppDestination.INSIGHTS)

            NavigationRequest.Settings -> at(AppTab.MORE, AppDestination.SETTINGS)
        }

    private fun at(tab: AppTab, vararg path: AppDestination) = NavigationTarget(tab, path.asList())
}
