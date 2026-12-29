package org.norviq.core.navigation

import androidx.annotation.StringRes
import org.norviq.core.ui.R

/** The icon of each row. The app has the drawings. */
enum class HubIcon {
    GROUPS,
    FRIENDS,
    BOARDS,
    MARKET_BRIEF,
    MARKETS,
    ECONOMY,
    INSIGHTS,
    REPORTS,
    CHART_BUILDER,
    BROKERS,
    SETTINGS,
    GOALS,
    NET_WORTH_FORECAST,
    RETIREMENT,
    SCENARIOS,
    SIMULATOR,
    GROW,
    TOOLS,
    TAX,
    TERMINAL_SIZING
}

/** What a row does. */
sealed interface HubAction {
    /** Opens a screen above the hub. */
    data class Push(val destination: AppDestination) : HubAction

    /** Leaves the hub for [tab], which takes care of [request]. The market brief is a card on Today, not a screen. */
    data class SelectTab(val tab: AppTab, val request: NavigationRequest) : HubAction
}

/** What a tap on a row leads to, once it is known what the user has paid for. */
sealed interface HubTap {
    data object Paywall : HubTap

    data class Perform(val action: HubAction) : HubTap
}

data class HubRow(
    val id: String,
    @StringRes val title: Int,
    val icon: HubIcon,
    val action: HubAction,
    /** Shown if it is above 0. */
    val newCount: Int = 0,
    val isPro: Boolean = false
) {
    fun tap(userIsPro: Boolean): HubTap = if (isPro && !userIsPro) HubTap.Paywall else HubTap.Perform(action)
}

data class HubSection(val id: String, @StringRes val title: Int, val rows: List<HubRow>)

/** Who is signed in. [name] is null while nobody knows. */
data class HubAccount(val name: String?, val initial: String)

private fun row(id: String, destination: AppDestination, icon: HubIcon, newCount: Int = 0, isPro: Boolean = false) =
    HubRow(id, destination.title, icon, HubAction.Push(destination), newCount, isPro)

/** The rows of More. One that is switched off is not there at all. */
object MoreHubModel {
    /** Groups need the friends too. The badges are the counts that the tab adds up. */
    fun sections(
        groupsEnabled: Boolean,
        socialEnabled: Boolean,
        groupsBadge: Int = 0,
        friendsBadge: Int = 0
    ): List<HubSection> = listOf(
        HubSection(
            "intelligence",
            R.string.intelligence,
            listOf(
                HubRow(
                    "marketBrief",
                    R.string.market_brief,
                    HubIcon.MARKET_BRIEF,
                    HubAction.SelectTab(AppTab.TODAY, NavigationRequest.MarketBrief)
                ),
                row("markets", AppDestination.MARKETS, HubIcon.MARKETS),
                row("economy", AppDestination.ECONOMY, HubIcon.ECONOMY),
                row("insights", AppDestination.INSIGHTS, HubIcon.INSIGHTS, isPro = true),
                row("reports", AppDestination.REPORTS, HubIcon.REPORTS),
                row("chartBuilder", AppDestination.CHART_BUILDER, HubIcon.CHART_BUILDER)
            )
        ),
        HubSection(
            "community",
            R.string.community,
            listOfNotNull(
                row("groups", AppDestination.GROUPS, HubIcon.GROUPS, groupsBadge)
                    .takeIf { groupsEnabled && socialEnabled },
                row("friends", AppDestination.FRIENDS, HubIcon.FRIENDS, friendsBadge).takeIf { socialEnabled },
                row("boards", AppDestination.BOARDS, HubIcon.BOARDS)
            )
        ),
        HubSection(
            "account",
            R.string.account,
            listOf(
                row("brokers", AppDestination.BROKERS, HubIcon.BROKERS),
                row("settings", AppDestination.SETTINGS, HubIcon.SETTINGS)
            )
        )
    )

    /** The name for the account row and the letter for its circle, chosen as Settings does. */
    fun account(username: String?, email: String?): HubAccount {
        val name = listOf(username, email).firstNotNullOfOrNull { text -> text?.trim()?.takeIf { it.isNotEmpty() } }
        // A character can take two places in the string.
        val initial = name?.let { it.substring(0, it.offsetByCodePoints(0, 1)).uppercase() }
        return HubAccount(name, initial ?: "?")
    }
}

/** The rows of Plan. */
object PlanHubModel {
    fun sections(): List<HubSection> = listOf(
        HubSection("goals", R.string.goals, listOf(row("goals", AppDestination.GOALS, HubIcon.GOALS))),
        HubSection(
            "yourFuture",
            R.string.your_future,
            listOf(
                row(
                    "netWorthForecast",
                    AppDestination.NET_WORTH_FORECAST,
                    HubIcon.NET_WORTH_FORECAST,
                    isPro = true
                ),
                row("retirement", AppDestination.RETIREMENT, HubIcon.RETIREMENT),
                row("scenarios", AppDestination.SCENARIOS, HubIcon.SCENARIOS, isPro = true),
                row("simulator", AppDestination.SIMULATOR, HubIcon.SIMULATOR),
                row("grow", AppDestination.GROW, HubIcon.GROW),
                row("tools", AppDestination.TOOLS, HubIcon.TOOLS)
            )
        ),
        HubSection(
            "tax",
            R.string.tax,
            listOf(
                row("taxStrategy", AppDestination.TAX, HubIcon.TAX),
                row("terminalSizing", AppDestination.TERMINAL_SIZING, HubIcon.TERMINAL_SIZING)
            )
        )
    )
}
