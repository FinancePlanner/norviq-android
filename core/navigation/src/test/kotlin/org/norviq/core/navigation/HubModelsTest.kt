package org.norviq.core.navigation

import android.content.res.Configuration
import android.content.res.Resources
import java.util.Locale
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.norviq.core.navigation.AppDestination.BOARDS
import org.norviq.core.navigation.AppDestination.BROKERS
import org.norviq.core.navigation.AppDestination.CHART_BUILDER
import org.norviq.core.navigation.AppDestination.CRYPTO
import org.norviq.core.navigation.AppDestination.ECONOMY
import org.norviq.core.navigation.AppDestination.FRIENDS
import org.norviq.core.navigation.AppDestination.GOALS
import org.norviq.core.navigation.AppDestination.GROUPS
import org.norviq.core.navigation.AppDestination.GROW
import org.norviq.core.navigation.AppDestination.INSIGHTS
import org.norviq.core.navigation.AppDestination.MARKETS
import org.norviq.core.navigation.AppDestination.NET_WORTH_FORECAST
import org.norviq.core.navigation.AppDestination.NOTIFICATIONS
import org.norviq.core.navigation.AppDestination.REPORTS
import org.norviq.core.navigation.AppDestination.RETIREMENT
import org.norviq.core.navigation.AppDestination.SCENARIOS
import org.norviq.core.navigation.AppDestination.SECURITY_CODE
import org.norviq.core.navigation.AppDestination.SETTINGS
import org.norviq.core.navigation.AppDestination.SIMULATOR
import org.norviq.core.navigation.AppDestination.TAX
import org.norviq.core.navigation.AppDestination.TERMINAL_SIZING
import org.norviq.core.navigation.AppDestination.TOOLS
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment

/** The cases of iOS `MoreHubModelTests`. The texts of a count are the screen's, and tested there. */
@RunWith(RobolectricTestRunner::class)
class HubModelsTest {
    private fun more(groups: Boolean = true, social: Boolean = true, groupsBadge: Int = 0, friendsBadge: Int = 0) =
        MoreHubModel.sections(groups, social, groupsBadge, friendsBadge)

    private val both get() = more() + PlanHubModel.sections()

    private val List<HubSection>.rows get() = flatMap { it.rows }

    private fun List<HubSection>.row(id: String) = rows.single { it.id == id }

    private fun List<HubSection>.ids() = associate { section -> section.id to section.rows.map { it.id } }

    private fun resources(tag: String): Resources = RuntimeEnvironment.getApplication().run {
        createConfigurationContext(
            Configuration(resources.configuration).apply { setLocale(Locale.forLanguageTag(tag)) }
        ).resources
    }

    private fun List<HubSection>.titles(tag: String) = resources(tag).let { texts ->
        map { section -> texts.getString(section.title) to section.rows.map { texts.getString(it.title) } }
    }

    @Test
    fun moreWithEverythingOff() = assertEquals(
        mapOf(
            "intelligence" to listOf("marketBrief", "markets", "economy", "insights", "reports", "chartBuilder"),
            "community" to listOf("boards"),
            "account" to listOf("brokers", "settings")
        ),
        MoreHubModel.sections(groupsEnabled = false, socialEnabled = false).ids()
    )

    @Test
    fun communityHasWhatIsSwitchedOn() {
        assertEquals(listOf("groups", "friends", "boards"), more().ids()["community"])
        assertEquals(listOf("friends", "boards"), more(groups = false).ids()["community"])
        assertEquals("Groups need the friends", listOf("boards"), more(social = false).ids()["community"])
        assertEquals(listOf("boards"), more(groups = false, social = false).ids()["community"])
    }

    @Test
    fun planHasGoalsTheFutureAndTax() = assertEquals(
        mapOf(
            "goals" to listOf("goals"),
            "yourFuture" to
                listOf("netWorthForecast", "retirement", "scenarios", "simulator", "grow", "tools"),
            "tax" to listOf("taxStrategy", "terminalSizing")
        ),
        PlanHubModel.sections().ids()
    )

    @Test
    fun theTextsAreThoseOfIos() {
        assertEquals(
            listOf(
                "Intelligence" to
                    listOf("Market brief", "Markets", "Economy", "Insights", "Reports", "Chart builder"),
                "Community" to listOf("Groups", "Friends", "Boards"),
                "Account" to listOf("Brokers and imports", "Settings"),
                "Goals" to listOf("Goals"),
                "Your future" to
                    listOf("Net worth forecast", "Retirement", "Scenarios", "Simulator", "Grow", "Tools"),
                "Tax" to listOf("Tax strategy", "Terminal sizing")
            ),
            both.titles("en")
        )
        assertEquals(
            listOf(
                "Inteligência" to
                    listOf(
                        "Briefing de mercado",
                        "Mercados",
                        "Economia",
                        "Perceções",
                        "Relatórios",
                        "Construtor de gráficos"
                    ),
                "Comunidade" to listOf("Grupos", "Amigos", "Fóruns"),
                "Conta" to listOf("Corretoras e importações", "Definições"),
                "Objetivos" to listOf("Objetivos"),
                "O seu futuro" to
                    listOf(
                        "Previsão do património",
                        "Reforma",
                        "Cenários",
                        "Simulador",
                        "Crescer",
                        "Ferramentas"
                    ),
                "Impostos" to listOf("Estratégia fiscal", "Dimensionamento terminal")
            ),
            both.titles("pt-PT")
        )
    }

    @Test
    fun theTabsHaveTheTitlesOfIos() {
        fun titles(tag: String) = AppTab.entries.map { resources(tag).getString(it.title) }

        assertEquals(listOf("Today", "Money", "Wealth", "Plan", "More"), titles("en"))
        assertEquals(listOf("Hoje", "Dinheiro", "Património", "Plano", "Mais"), titles("pt-PT"))
    }

    /** Chart builder and Tax strategy have a free first screen, so they are not marked. */
    @Test
    fun threeRowsArePro() =
        assertEquals(listOf("insights", "netWorthForecast", "scenarios"), both.rows.filter { it.isPro }.map { it.id })

    @Test
    fun marketBriefIsOnTodayAndEverythingElseOpensAboveTheHub() {
        assertEquals(
            HubAction.SelectTab(AppTab.TODAY, NavigationRequest.MarketBrief),
            more().row("marketBrief").action
        )
        assertEquals(
            listOf(
                MARKETS, ECONOMY, INSIGHTS, REPORTS, CHART_BUILDER, GROUPS, FRIENDS, BOARDS, BROKERS, SETTINGS,
                GOALS, NET_WORTH_FORECAST, RETIREMENT, SCENARIOS, SIMULATOR, GROW, TOOLS, TAX, TERMINAL_SIZING
            ).map { HubAction.Push(it) },
            both.rows.drop(1).map { it.action }
        )
    }

    /** One without a row would be finished one day and never be seen. */
    @Test
    fun everyDestinationHasAWayIn() {
        val pushed = both.rows.mapNotNull { (it.action as? HubAction.Push)?.destination }

        // The first opens from the security settings, the others from Wealth and from Today. All to come.
        assertEquals(listOf(SECURITY_CODE, CRYPTO, NOTIFICATIONS), AppDestination.entries - pushed.toSet())
    }

    @Test
    fun whatIsNewIsCountedOnItsOwnRow() {
        fun counts(sections: List<HubSection>) =
            sections.rows.filter { it.newCount != 0 }.associate { it.id to it.newCount }

        assertEquals(mapOf("groups" to 2), counts(more(groupsBadge = 2)))
        assertEquals(mapOf("friends" to 3), counts(more(friendsBadge = 3)))
        assertEquals(mapOf("groups" to 2, "friends" to 1), counts(more(groupsBadge = 2, friendsBadge = 1)))
        assertEquals(emptyMap<String, Int>(), counts(both))
    }

    @Test
    fun rowsHaveAnIdAndAnIconOfTheirOwn() {
        val rows = both.rows
        assertEquals(rows.size, rows.map { it.id }.toSet().size)
        assertEquals(HubIcon.entries, rows.map { it.icon }.sorted())
    }

    @Test
    fun aProRowIsThePaywallForWhoHasNoPro() {
        listOf("insights", "netWorthForecast", "scenarios").forEach { id ->
            val row = both.row(id)
            assertEquals(id, HubTap.Paywall, row.tap(userIsPro = false))
            assertEquals(id, HubTap.Perform(row.action), row.tap(userIsPro = true))
        }
    }

    @Test
    fun otherRowsDoNotAskForPro() = both.rows.filterNot { it.isPro }.forEach { row ->
        listOf(true, false).forEach { assertEquals(row.id, HubTap.Perform(row.action), row.tap(userIsPro = it)) }
    }

    @Test
    fun theAccountIsTheUsernameOrElseTheEmail() {
        assertEquals(HubAccount("alex", "A"), MoreHubModel.account("alex", "a@b.c"))
        assertEquals(HubAccount("alex", "A"), MoreHubModel.account(" alex\n", null))
        assertEquals(HubAccount("zoe@b.c", "Z"), MoreHubModel.account("  ", "zoe@b.c"))
        assertEquals(HubAccount("élia", "É"), MoreHubModel.account(null, "élia"))
        assertEquals("Not half of a character", HubAccount("😀x", "😀"), MoreHubModel.account("😀x", null))
        assertEquals(HubAccount(null, "?"), MoreHubModel.account(null, " "))
    }
}
