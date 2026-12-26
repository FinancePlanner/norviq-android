package org.norviq.core.navigation

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/** Which tab is open, and what is open in each of them. Every change makes a new one. */
@Serializable
data class TabStacks(
    val selected: AppTab = AppTab.TODAY,
    /** What is above the root, for the tabs that have something there. */
    private val pushed: Map<AppTab, List<NorviqRoute>> = emptyMap()
) {
    /** The stack of [tab]. It always begins with the root. */
    operator fun get(tab: AppTab): List<NorviqRoute> = listOf(NorviqRoute.Root(tab)) + pushed[tab].orEmpty()

    /** The tabs whose stacks going back leads through. The way out is always by way of Today. */
    val shown: List<AppTab> get() = listOf(AppTab.TODAY, selected).distinct()

    /** Another tab opens as it was left. The one that is open goes to its root. */
    fun tap(tab: AppTab): TabStacks = if (tab == selected) with(tab, emptyList()) else copy(selected = tab)

    /** Opens [route] above the screen that is open. Again for the same one does nothing: that was a second tap. */
    fun push(route: NorviqRoute): TabStacks =
        if (this[selected].last() == route) this else with(selected, pushed[selected].orEmpty() + route)

    fun back(): TabStacks {
        val open = pushed[selected].orEmpty()
        return if (open.isEmpty()) copy(selected = AppTab.TODAY) else with(selected, open.dropLast(1))
    }

    fun open(target: NavigationTarget): TabStacks =
        copy(selected = target.tab).with(target.tab, target.pathReplacing(pushed[target.tab].orEmpty()))

    private fun with(tab: AppTab, path: List<NorviqRoute>) =
        copy(pushed = if (path.isEmpty()) pushed - tab else pushed + (tab to path))

    fun toJson(): String = Json.encodeToString(this)

    companion object {
        /** Null for what another version of the app has saved, if this one does not know a screen in it. */
        fun fromJson(saved: String): TabStacks? = try {
            Json.decodeFromString<TabStacks>(saved)
        } catch (_: IllegalArgumentException) {
            null
        }
    }
}
