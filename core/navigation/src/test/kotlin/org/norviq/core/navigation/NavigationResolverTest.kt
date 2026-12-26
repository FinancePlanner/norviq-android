package org.norviq.core.navigation

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.norviq.core.navigation.AppDestination.BOARDS
import org.norviq.core.navigation.AppDestination.CRYPTO
import org.norviq.core.navigation.AppDestination.FRIENDS
import org.norviq.core.navigation.AppDestination.GOALS
import org.norviq.core.navigation.AppDestination.GROUPS
import org.norviq.core.navigation.AppDestination.INSIGHTS
import org.norviq.core.navigation.AppDestination.REPORTS
import org.norviq.core.navigation.AppDestination.SETTINGS
import org.norviq.core.navigation.AppDestination.TAX
import org.norviq.core.navigation.AppTab.MONEY
import org.norviq.core.navigation.AppTab.MORE
import org.norviq.core.navigation.AppTab.PLAN
import org.norviq.core.navigation.AppTab.TODAY
import org.norviq.core.navigation.AppTab.WEALTH

/** The cases of iOS `NavigationResolverTests`, and of `HomeNavigationTests` what is about the path. */
class NavigationResolverTest {
    private fun target(request: NavigationRequest, groups: Boolean = true, social: Boolean = true) =
        NavigationResolver.target(request, groupsEnabled = groups, socialEnabled = social)

    private fun assertLandsOn(tab: AppTab, vararg path: AppDestination, requests: List<NavigationRequest>) =
        requests.forEach { assertEquals("$it", NavigationTarget(tab, path.asList()), target(it)) }

    @Test
    fun theTabsAreInOrder() = assertEquals(listOf(TODAY, MONEY, WEALTH, PLAN, MORE), AppTab.entries)

    @Test
    fun requestsLandOnTheRootOfATab() {
        assertLandsOn(
            WEALTH,
            requests =
                listOf(
                    NavigationRequest.Stock("AAPL"),
                    NavigationRequest.Portfolio(automation = null),
                    NavigationRequest.Portfolio(automation = "rebalance"),
                    NavigationRequest.ThesisWatch,
                    NavigationRequest.Rebalancing(portfolioId = null),
                    NavigationRequest.Rebalancing(portfolioId = "p1")
                )
        )
        assertLandsOn(MONEY, requests = listOf(NavigationRequest.Budget))
        assertLandsOn(TODAY, requests = listOf(NavigationRequest.MarketBrief))
    }

    @Test
    fun requestsLandOnAScreenAboveTheRoot() {
        assertLandsOn(WEALTH, CRYPTO, requests = listOf(NavigationRequest.Crypto))
        assertLandsOn(PLAN, TAX, requests = listOf(NavigationRequest.Tax))
        assertLandsOn(PLAN, GOALS, requests = listOf(NavigationRequest.Goals))
        assertLandsOn(
            MORE,
            FRIENDS,
            requests =
                listOf(
                    NavigationRequest.Social(inviteCode = null, section = null),
                    NavigationRequest.Social(inviteCode = "ABC", section = "requests")
                )
        )
        assertLandsOn(MORE, GROUPS, requests = listOf(NavigationRequest.Groups))
        assertLandsOn(MORE, BOARDS, requests = listOf(NavigationRequest.BoardPost))
        assertLandsOn(MORE, REPORTS, requests = listOf(NavigationRequest.Reports))
        assertLandsOn(MORE, INSIGHTS, requests = listOf(NavigationRequest.Insights))
        assertLandsOn(MORE, SETTINGS, requests = listOf(NavigationRequest.Settings))
    }

    @Test
    fun whatIsSwitchedOffHasNoTarget() {
        val friends = NavigationRequest.Social(inviteCode = null, section = null)
        assertNull(target(friends, social = false))
        assertNull(target(friends, groups = false, social = false))
        assertEquals(NavigationTarget(MORE, listOf(FRIENDS)), target(friends, groups = false))

        assertNull(target(NavigationRequest.Groups, groups = false))
        assertNull(target(NavigationRequest.Groups, groups = false, social = false))
        assertNull("Groups need the friends", target(NavigationRequest.Groups, social = false))
    }

    @Test
    fun theSwitchesConcernNobodyElse() {
        val others =
            listOf(
                NavigationRequest.Stock("AAPL"),
                NavigationRequest.Tax,
                NavigationRequest.Budget,
                NavigationRequest.MarketBrief,
                NavigationRequest.BoardPost,
                NavigationRequest.Settings
            )
        listOf(false to false, false to true, true to false).forEach { (groups, social) ->
            others.forEach { assertEquals("$it", target(it), target(it, groups, social)) }
        }
    }

    private val groups = NorviqRoute.Destination(GROUPS)
    private val settings = NorviqRoute.Destination(SETTINGS)

    /** Stands for a screen that Groups has opened itself. */
    private val aGroup = NorviqRoute.Destination(FRIENDS)

    @Test
    fun aTargetReplacesWhatElseIsOpen() {
        val target = NavigationTarget(MORE, listOf(GROUPS))

        assertEquals(listOf(groups), target.pathReplacing(listOf(settings)))
        assertEquals(listOf(groups), target.pathReplacing(emptyList()))
        assertEquals(listOf(groups), target.pathReplacing(listOf(settings, groups)))
    }

    /** Groups follows a link itself. Replacing the path would close the group that is open. */
    @Test
    fun aTargetTheUserIsInsideOfKeepsWhatIsAboveIt() {
        val target = NavigationTarget(MORE, listOf(GROUPS))

        assertEquals(listOf(groups, aGroup), target.pathReplacing(listOf(groups, aGroup)))
        assertEquals(listOf(groups), target.pathReplacing(listOf(groups)))
    }

    @Test
    fun aTargetWithoutAPathIsTheRoot() = assertEquals(
        emptyList<NorviqRoute>(),
        NavigationTarget(MORE, emptyList()).pathReplacing(listOf(groups, aGroup))
    )
}
