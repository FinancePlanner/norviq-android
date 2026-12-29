package org.norviq.core.navigation

import kotlin.random.Random
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import org.norviq.core.navigation.NorviqRoute.Destination

/** Which tab is open, and what is open in each of them. Every change makes a new one. */
@Serializable
data class TabStacks(
    val selected: AppTab = AppTab.TODAY,
    /** What is above the root, for the tabs that have something there. */
    private val pushed: Map<AppTab, List<Destination>> = emptyMap(),
    /** The number of the next screen that is opened, in any tab. */
    private val nextVisit: Int = 0
) {
    /** The stack of [tab]. It always begins with the root. */
    operator fun get(tab: AppTab): List<NorviqRoute> = listOf(NorviqRoute.Root(tab)) + pushed[tab].orEmpty()

    /** The screen that is open. Any other can still be seen for a moment, but has no more say. */
    val top: NorviqRoute get() = this[selected].last()

    /** The tabs whose stacks going back leads through. The way out is always by way of Today. */
    val shown: List<AppTab> get() = listOf(AppTab.TODAY, selected).distinct()

    /** Another tab opens as it was left. The one that is open goes to its root. */
    fun tap(tab: AppTab): TabStacks = if (tab == selected) with(tab, emptyList()) else copy(selected = tab)

    /** Opens [destination] above the open screen. Again for the same one does nothing: that was a second tap. */
    fun push(destination: AppDestination): TabStacks {
        val open = pushed[selected].orEmpty()
        if (open.lastOrNull()?.destination == destination) return this
        return with(selected, open + Destination(destination, nextVisit)).copy(nextVisit = nextVisit + 1)
    }

    fun back(): TabStacks {
        val open = pushed[selected].orEmpty()
        return if (open.isEmpty()) copy(selected = AppTab.TODAY) else with(selected, open.dropLast(1))
    }

    fun open(target: NavigationTarget): TabStacks {
        val there = copy(selected = target.tab)
        val current = pushed[target.tab].orEmpty().map { it.destination }
        val path = target.pathReplacing(current)
        return if (path == current) there else path.fold(there.with(target.tab, emptyList()), TabStacks::push)
    }

    private fun with(tab: AppTab, path: List<Destination>) =
        copy(pushed = if (path.isEmpty()) pushed - tab else pushed + (tab to path))

    fun toJson(): String = Json.encodeToString(this)

    companion object {
        /**
         * Begins anew if another version of the app has saved something that this one does not know. What the screens
         * had saved under the old numbers is still there, and the new ones are far from them.
         */
        fun fromJson(saved: String): TabStacks = try {
            Json.decodeFromString<TabStacks>(saved)
        } catch (_: IllegalArgumentException) {
            TabStacks().copy(nextVisit = Random.nextInt(FAR_FROM_THE_OLD, Int.MAX_VALUE / 2))
        }

        private const val FAR_FROM_THE_OLD = 1_000_000
    }
}
