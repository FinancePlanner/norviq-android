package org.norviq.core.navigation

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.norviq.core.navigation.AppDestination.GOALS
import org.norviq.core.navigation.AppDestination.GROUPS
import org.norviq.core.navigation.AppDestination.SETTINGS
import org.norviq.core.navigation.AppDestination.TAX
import org.norviq.core.navigation.AppTab.MONEY
import org.norviq.core.navigation.AppTab.MORE
import org.norviq.core.navigation.AppTab.PLAN
import org.norviq.core.navigation.AppTab.TODAY
import org.norviq.core.navigation.NorviqRoute.Destination
import org.norviq.core.navigation.NorviqRoute.Root

class TabStacksTest {
    /** What is above the root. */
    private fun TabStacks.path(tab: AppTab) = this[tab].drop(1).map { (it as Destination).destination }

    private val taxOpen = TabStacks().tap(PLAN).push(TAX)

    @Test
    fun beginsOnTodayWithNothingOpen() {
        val stacks = TabStacks()
        assertEquals(TODAY, stacks.selected)
        AppTab.entries.forEach { assertEquals(listOf(Root(it)), stacks[it]) }
    }

    @Test
    fun everyTabKeepsItsOwnStack() {
        val stacks = taxOpen.tap(MORE).push(SETTINGS).tap(TODAY).tap(PLAN)

        assertEquals(PLAN, stacks.selected)
        assertEquals(Root(PLAN), stacks[PLAN].first())
        assertEquals(listOf(TAX), stacks.path(PLAN))
        assertEquals(listOf(SETTINGS), stacks.path(MORE))
        assertEquals(listOf(Root(TODAY)), stacks[TODAY])
    }

    @Test
    fun tappingTheOpenTabGoesToItsRoot() {
        val stacks = taxOpen.tap(PLAN)

        assertEquals(PLAN, stacks.selected)
        assertEquals(listOf(Root(PLAN)), stacks[PLAN])
        assertEquals(stacks, stacks.tap(PLAN))
    }

    @Test
    fun backGoesToTheRootThenToToday() {
        val hub = taxOpen.back()
        assertEquals(PLAN, hub.selected)
        assertEquals(listOf(Root(PLAN)), hub[PLAN])

        val today = hub.back()
        assertEquals(TODAY, today.selected)
        assertEquals(listOf(Root(PLAN)), today[PLAN])
        assertEquals(TabStacks(), TabStacks().back())
    }

    @Test
    fun backShowsWhatWasOpenOnToday() {
        val stacks = TabStacks().push(SETTINGS).tap(MONEY)

        assertEquals(listOf(TODAY, MONEY), stacks.shown)
        val back = stacks.back()
        assertEquals(listOf(TODAY), back.shown)
        assertEquals(listOf(SETTINGS), back.path(TODAY))
    }

    /** Two quick taps on a row are one. */
    @Test
    fun theScreenOnTopIsNotOpenedTwice() = assertEquals(taxOpen, taxOpen.push(TAX))

    @Test
    fun aTargetSelectsItsTabAndReplacesItsStack() {
        val stacks = taxOpen.tap(MONEY).open(NavigationTarget(PLAN, listOf(GOALS)))

        assertEquals(PLAN, stacks.selected)
        assertEquals(listOf(GOALS), stacks.path(PLAN))
        assertEquals(TODAY, stacks.open(NavigationTarget(TODAY, emptyList())).selected)
    }

    @Test
    fun aTargetTheUserIsInsideOfChangesNothingThere() {
        val stacks = TabStacks().tap(MORE).push(GROUPS).push(SETTINGS)

        assertEquals(stacks[MORE], stacks.tap(TODAY).open(NavigationTarget(MORE, listOf(GROUPS)))[MORE])
    }

    /** The one on top is the one that is open. Any other can only be on its way out. */
    @Test
    fun theOpenScreenIsTheTopOfTheSelectedTab() {
        assertEquals(Root(TODAY), TabStacks().top)
        assertEquals(taxOpen[PLAN].last(), taxOpen.top)
        assertEquals(Root(MORE), taxOpen.tap(MORE).top)
    }

    /** What a screen has saved is found again by its key, and must not be found by the next one. */
    @Test
    fun everyVisitIsAnother() {
        val again = taxOpen.back().push(TAX)
        assertNotEquals(taxOpen.top, again.top)
        assertNotEquals(taxOpen.top.key, again.top.key)

        val twice = taxOpen.push(GOALS).push(TAX)
        assertEquals("One stack", 4, twice[PLAN].map { it.key }.toSet().size)
        val replaced = taxOpen.open(NavigationTarget(PLAN, listOf(GOALS))).open(NavigationTarget(PLAN, listOf(TAX)))
        assertNotEquals(taxOpen.top.key, replaced.top.key)

        val inTheNextProcess = TabStacks.fromJson(taxOpen.back().toJson()).push(TAX)
        assertNotEquals(taxOpen.top.key, inTheNextProcess.top.key)
    }

    @Test
    fun whatIsSavedComesBack() {
        val stacks = taxOpen.tap(MORE).push(GROUPS)

        assertEquals(stacks, TabStacks.fromJson(stacks.toJson()))
    }

    /** After an update, what the version before has saved can name a screen that is gone. */
    @Test
    fun whatThisVersionDoesNotKnowIsNotOpened() {
        val saved = taxOpen.toJson()
        assertTrue(saved, "TAX" in saved)

        listOf(saved.replace("TAX", "ASTROLOGY"), saved.replace("\"visit\":0", "\"was\":0"), "{").forEach { unknown ->
            assertNotEquals(saved, unknown)
            val stacks = TabStacks.fromJson(unknown)
            assertEquals(TODAY, stacks.selected)
            AppTab.entries.forEach { assertEquals(listOf(Root(it)), stacks[it]) }
            // What its screens have saved is still there.
            assertNotEquals(taxOpen.top.key, stacks.tap(PLAN).push(TAX).top.key)
        }
    }

    /** What a screen has saved is found again by them. */
    @Test
    fun keysAreTextAndDifferForEveryRoute() {
        val routes = AppTab.entries.map { Root(it) } + AppDestination.entries.map { Destination(it, visit = 7) }

        assertEquals(routes.size, routes.map { it.key }.toSet().size)
        assertEquals("root", Root(PLAN).key.substringBefore(' '))
        assertEquals("destination TAX 7", Destination(TAX, visit = 7).key)
    }
}
