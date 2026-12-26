package org.norviq.core.navigation

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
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
    private val taxOpen = TabStacks().tap(PLAN).push(Destination(TAX))

    @Test
    fun beginsOnTodayWithNothingOpen() {
        val stacks = TabStacks()
        assertEquals(TODAY, stacks.selected)
        AppTab.entries.forEach { assertEquals(listOf(Root(it)), stacks[it]) }
    }

    @Test
    fun everyTabKeepsItsOwnStack() {
        val stacks = taxOpen.tap(MORE).push(Destination(SETTINGS)).tap(TODAY).tap(PLAN)

        assertEquals(PLAN, stacks.selected)
        assertEquals(listOf(Root(PLAN), Destination(TAX)), stacks[PLAN])
        assertEquals(listOf(Root(MORE), Destination(SETTINGS)), stacks[MORE])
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

        assertEquals(TabStacks(), hub.back())
        assertEquals(TabStacks(), TabStacks().back())
    }

    @Test
    fun backShowsWhatWasOpenOnToday() {
        val stacks = TabStacks().push(Destination(SETTINGS)).tap(MONEY)

        assertEquals(listOf(TODAY, MONEY), stacks.shown)
        val back = stacks.back()
        assertEquals(listOf(TODAY), back.shown)
        assertEquals(listOf(Root(TODAY), Destination(SETTINGS)), back[TODAY])
    }

    /** Two quick taps on a row are one. */
    @Test
    fun theScreenOnTopIsNotOpenedTwice() = assertEquals(taxOpen, taxOpen.push(Destination(TAX)))

    @Test
    fun aTargetSelectsItsTabAndReplacesItsStack() {
        val stacks = taxOpen.tap(MONEY).open(NavigationTarget(PLAN, listOf(GOALS)))

        assertEquals(PLAN, stacks.selected)
        assertEquals(listOf(Root(PLAN), Destination(GOALS)), stacks[PLAN])
        assertEquals(TODAY, stacks.open(NavigationTarget(TODAY, emptyList())).selected)
    }

    @Test
    fun whatIsSavedComesBack() {
        val stacks = taxOpen.tap(MORE).push(Destination(GROUPS))

        assertEquals(stacks, TabStacks.fromJson(stacks.toJson()))
    }

    /** After an update, what the version before has saved can name a screen that is gone. */
    @Test
    fun whatThisVersionDoesNotKnowIsNotOpened() {
        val saved = taxOpen.toJson()
        assertTrue(saved, "TAX" in saved)

        assertNull(TabStacks.fromJson(saved.replace("TAX", "ASTROLOGY")))
        assertNull(TabStacks.fromJson("{"))
    }

    /** What a screen has saved is found again by them. */
    @Test
    fun keysAreTextAndDifferForEveryRoute() {
        val routes = AppTab.entries.map { Root(it) } + AppDestination.entries.map { Destination(it) }

        assertEquals(routes.size, routes.map { it.key }.toSet().size)
        assertEquals("root", Root(PLAN).key.substringBefore(' '))
        assertEquals("destination TAX", Destination(TAX).key)
    }
}
