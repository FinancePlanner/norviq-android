package org.norviq.app.ui

import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.DeviceConfigurationOverride
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.WindowInsets
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertHasClickAction
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.assertWidthIsAtLeast
import androidx.compose.ui.test.click
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isHeading
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.isSelectable
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.intl.LocaleList
import androidx.compose.ui.unit.dp
import androidx.core.graphics.Insets
import androidx.core.view.WindowInsetsCompat
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewmodel.compose.viewModel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.norviq.core.designsystem.theme.NorviqTheme
import org.norviq.core.navigation.AppDestination
import org.norviq.core.navigation.AppTab
import org.norviq.core.navigation.HubAccount
import org.norviq.core.navigation.MoreHubModel
import org.norviq.core.navigation.NavigationTarget
import org.norviq.core.navigation.NorviqRoute
import org.norviq.core.navigation.NorviqRoute.Destination
import org.norviq.core.navigation.TabStacks
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

private val Tabs = listOf("Today", "Money", "Wealth", "Plan", "More")

@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w360dp-h800dp-xhdpi")
class ShellTest {
    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()
    private val cleared = mutableListOf<AppDestination>()

    private fun showShell() = compose.setContent { NorviqTheme { TabShell("0.1.0", onOpenDebugMenu = null) } }

    private fun tab(title: String) = compose.onNode(hasText(title) and isSelectable())

    private fun row(title: String) = compose.onNode(hasText(title) and hasRole(Role.Button))

    private fun hasRole(role: Role) = SemanticsMatcher.expectValue(SemanticsProperties.Role, role)

    private fun open(tab: String, row: String) {
        tab(tab).performClick()
        row(row).performScrollTo().performClick()
    }

    private fun assertTitle(title: String) {
        compose.waitForIdle()
        compose.onNode(hasText(title) and isHeading()).assertExists()
    }

    private fun back() = compose.runOnUiThread { compose.activity.onBackPressedDispatcher.onBackPressed() }

    private fun isComingLater() = compose.onNodeWithText("Coming in a later build").assertExists()

    @Test
    fun theFiveTabsHaveANameARoleAndRoomForAFinger() {
        showShell()

        val tabs = compose.onAllNodes(isSelectable()).fetchSemanticsNodes()
        assertEquals(Tabs, tabs.map { node -> node.config[SemanticsProperties.Text].joinToString { it.text } })
        Tabs.forEach { title ->
            tab(title).assert(hasRole(Role.Tab)).assertHasClickAction()
                .assertWidthIsAtLeast(48.dp).assertHeightIsAtLeast(48.dp)
            tab(title).performClick().assertIsSelected()
            assertEquals("One at a time", 1, tabs().count { it })
        }
    }

    private fun tabs() = compose.onAllNodes(isSelectable()).fetchSemanticsNodes().map {
        it.config[SemanticsProperties.Selected]
    }

    @Test
    fun aRowOpensItsScreenAndBackLeadsToTheHubAndThenToToday() {
        showShell()
        open("Plan", "Tax strategy")
        assertTitle("Tax strategy")
        isComingLater()

        back()
        assertTitle("Plan")
        tab("Plan").assertIsSelected()

        back()
        assertTitle("Today")
        tab("Today").assertIsSelected()
        assertFalse("The next one leaves the app", compose.activity.onBackPressedDispatcher.hasEnabledCallbacks())
    }

    @Test
    fun theArrowGoesBackToo() {
        showShell()
        open("Plan", "Tax strategy")

        compose.onNode(hasContentDescription("Back")).assertHasClickAction().performClick()

        assertTitle("Plan")
        compose.onNode(hasContentDescription("Back")).assertDoesNotExist()
    }

    @Test
    fun everyTabKeepsItsStackAndItsOwnTapGoesToTheRoot() {
        showShell()
        open("Plan", "Tax strategy")
        open("More", "Reports")
        tab("Plan").performClick()
        assertTitle("Tax strategy")
        tab("More").performClick()
        assertTitle("Reports")

        tab("More").performClick()

        assertTitle("More")
        tab("Plan").performClick()
        assertTitle("Tax strategy")
    }

    @Test
    fun marketBriefIsOnToday() {
        showShell()
        open("More", "Market brief")

        tab("Today").assertIsSelected()
        assertTitle("Today")
    }

    @Test
    fun aProRowOpensItsPlaceholderAndSaysThatItIsPro() {
        showShell()
        tab("More").performClick()
        val insights = row("Insights").performScrollTo()
        assertEquals("Insights, Pro", spoken(insights))

        insights.performClick()

        assertTitle("Insights")
        isComingLater()
    }

    /** What a screen reader says for it in one go. */
    private fun spoken(node: SemanticsNodeInteraction) =
        node.fetchSemanticsNode().config[SemanticsProperties.Text].joinToString { it.text }

    @Test
    fun theAccountOpensSettings() {
        showShell()
        tab("More").performClick()

        val account = row("Account").performScrollTo()
        assertEquals("Account", spoken(account))
        account.performClick()

        assertTitle("Settings")
    }

    @Test
    fun everyRowHasRoomForAFinger() {
        showShell()
        listOf("Plan", "More").forEach { hub ->
            tab(hub).performClick()
            compose.waitForIdle()
            val rows = compose.onAllNodes(hasRole(Role.Button))
            val count = rows.fetchSemanticsNodes().size
            assertTrue("$hub has $count", count >= 9)
            repeat(count) { rows[it].assertHeightIsAtLeast(48.dp).assertWidthIsAtLeast(48.dp) }
        }
    }

    /** The server answers after the hub is on the screen. */
    @Test
    fun theHubFollowsWhatIsSwitchedOn() {
        var switches by mutableStateOf(false to false)
        compose.setContent {
            NorviqTheme { TabShell("0.1.0", null, groupsEnabled = switches.first, socialEnabled = switches.second) }
        }
        tab("More").performClick()
        listOf(
            (false to false) to emptyList(),
            (true to true) to listOf("Groups", "Friends"),
            (true to false) to emptyList(),
            (false to true) to listOf("Friends")
        ).forEach { (next, shown) ->
            switches = next
            compose.waitForIdle()
            row("Boards").assertExists()
            val found = listOf("Groups", "Friends").filter {
                compose.onAllNodes(hasText(it)).fetchSemanticsNodes().isNotEmpty()
            }
            assertEquals("$next", shown, found)
        }
    }

    @Test
    fun whatIsNewIsCounted() {
        compose.setContent {
            NorviqTheme { HubSections(MoreHubModel.sections(true, true, groupsBadge = 1, friendsBadge = 3), {}) }
        }

        assertEquals("Groups, 1 new", spoken(row("Groups")))
        assertEquals("Friends, 3 new", spoken(row("Friends")))
        assertEquals("Boards", spoken(row("Boards")))
    }

    @Test
    @Config(qualifiers = "pt-rPT")
    fun oneNewOneIsCountedInPortugueseToo() {
        compose.setContent {
            NorviqTheme { HubSections(MoreHubModel.sections(true, true, groupsBadge = 1, friendsBadge = 3), {}) }
        }

        assertEquals("Grupos, 1 nova", spoken(row("Grupos")))
        assertEquals("Amigos, 3 novas", spoken(row("Amigos")))
    }

    private fun isAtTheBottom(): Boolean {
        val tabs = Tabs.map { tab(it).fetchSemanticsNode().boundsInRoot }
        assertTrue("In a line", tabs.map { it.top }.distinct().size == 1 || tabs.map { it.left }.distinct().size == 1)
        return tabs.map { it.top }.distinct().size == 1
    }

    @Test
    @Config(qualifiers = "w599dp-h960dp")
    fun aPhoneHasABar() {
        showShell()
        assertTrue(isAtTheBottom())
    }

    @Test
    @Config(qualifiers = "w600dp-h960dp")
    fun anythingWiderHasARail() {
        showShell()
        assertFalse(isAtTheBottom())
        open("Plan", "Tax strategy")
        assertTitle("Tax strategy")
    }

    /** All five can still be reached. */
    @Test
    @Config(qualifiers = "w800dp-h300dp-land")
    fun theRailScrollsOnAPhoneOnItsSide() {
        showShell()
        tab("More").performScrollTo().performClick()
        assertTitle("More")
    }

    @Test
    fun theButtonAboveTheBarIsThereOnlyIfItIsGiven() {
        compose.setContent {
            NorviqTheme { TabShell("0.1.0", null, quickQ = { TextButton({}) { Text("Q") } }) }
        }
        val button = compose.onNodeWithText("Q").fetchSemanticsNode().boundsInRoot

        assertTrue("$button", button.bottom <= tab("More").fetchSemanticsNode().boundsInRoot.top)
        assertTrue("$button", button.left > compose.activity.window.decorView.width / 2)
    }

    // While one screen fades out and the next one in.

    private fun centreOf(node: SemanticsNodeInteraction) = node.fetchSemanticsNode().boundsInRoot.center

    /** What a finger does, whatever is under it by then. */
    private fun touch(at: Offset) {
        compose.onRoot().performTouchInput { click(at) }
        compose.waitForIdle()
    }

    /** Runs [actions] with [millis] between them, and then lets the last fade end. */
    private fun quickly(millis: Long, vararg actions: () -> Unit) {
        compose.waitForIdle()
        compose.mainClock.autoAdvance = false
        actions.forEach {
            it()
            compose.mainClock.advanceTimeBy(millis)
            compose.waitForIdle()
        }
        compose.mainClock.autoAdvance = true
        compose.waitForIdle()
    }

    @Test
    fun twoQuickTapsOnTheArrowGoBackOnce() {
        showShell()
        listOf(16L, 48L, 100L, 150L).forEach { millis ->
            tab("Today").performClick()
            open("Plan", "Tax strategy")
            assertTitle("Tax strategy")
            val arrow = centreOf(compose.onNode(hasContentDescription("Back")))

            quickly(millis, { touch(arrow) }, { touch(arrow) })

            tab("Plan").assertIsSelected()
            assertTitle("Plan")
        }
    }

    @Test
    fun aRowOfTheTabThatWasLeftOpensNothing() {
        showShell()
        listOf(16L, 48L, 100L, 150L).forEach { millis ->
            tab("Plan").performClick()
            assertTitle("Plan")
            val today = centreOf(tab("Today"))
            val goals = centreOf(row("Goals"))

            quickly(millis, { touch(today) }, { touch(goals) })

            tab("Today").assertIsSelected()
            assertTitle("Today")
            tab("Plan").performClick()
            assertTitle("Plan")
        }
    }

    /**
     * The hub is still in the stack then, but below the screen that the first press has opened. A finger does not get
     * through to it, but a screen reader does.
     */
    @Test
    fun ofTwoRowsPressedAtOnceTheFirstOneOpens() {
        showShell()
        tab("Plan").performClick()
        assertTitle("Plan")
        val press = { title: String ->
            {
                row(title).performSemanticsAction(SemanticsActions.OnClick)
                Unit
            }
        }

        quickly(48, press("Goals"), press("Retirement"))

        assertTitle("Goals")
        back()
        assertTitle("Plan")
    }

    @Test
    fun theMenuDoesNotOpenFromATabThatWasLeft() {
        var opened = 0
        compose.setContent { NorviqTheme { TabShell("0.1.0", onOpenDebugMenu = { opened++ }) } }
        tab("More").performClick()
        val version = compose.onNodeWithText("Version 0.1.0").performScrollTo()

        quickly(48, { tab("Today").performClick() }, { version.performSemanticsAction(SemanticsActions.OnLongClick) })

        assertEquals(0, opened)
    }

    /** The screen of the first time is still fading out when the second one comes. */
    @Test
    fun theSameScreenAgainAtOnceBeginsAnew() {
        compose.setContent { CountingShell() }
        open("Plan", "Tax strategy")
        count(AppDestination.TAX)

        quickly(
            48,
            { compose.onNodeWithText("Leave").performClick() },
            { row("Tax strategy").performSemanticsAction(SemanticsActions.OnClick) }
        )

        assertCounted(AppDestination.TAX, 0, 0)
        assertEquals(listOf(AppDestination.TAX), cleared)
    }

    // The bar.

    private fun insets(keyboard: Int) = WindowInsetsCompat.Builder()
        .setInsets(WindowInsetsCompat.Type.navigationBars(), Insets.of(0, 0, 0, 96))
        .setInsets(WindowInsetsCompat.Type.ime(), Insets.of(0, 0, 0, keyboard))
        .build()

    /** As in Android's own apps, the keyboard covers the bar. What is above the bar makes room for the keyboard. */
    @Test
    fun theKeyboardDoesNotMoveTheBar() {
        var keyboard by mutableIntStateOf(0)
        compose.setContent {
            DeviceConfigurationOverride(DeviceConfigurationOverride.WindowInsets(insets(keyboard))) {
                NorviqTheme {
                    TabShell("0.1.0", null) { _, _ ->
                        Box(Modifier.fillMaxSize().safeDrawingPadding().testTag("free"))
                    }
                }
            }
        }
        open("Plan", "Tax strategy")
        val before = tab("Today").fetchSemanticsNode().boundsInRoot
        val bottom = compose.onAllNodes(isRoot())[0].fetchSemanticsNode().boundsInRoot.bottom

        keyboard = 600
        compose.waitForIdle()

        assertEquals(before, tab("Today").fetchSemanticsNode().boundsInRoot)
        assertEquals(bottom - 600, compose.onNodeWithTag("free").fetchSemanticsNode().boundsInRoot.bottom, 1f)
    }

    private fun layoutOf(text: SemanticsNodeInteraction): TextLayoutResult {
        val found = mutableListOf<TextLayoutResult>()
        text.performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(found) }
        return found.single()
    }

    private fun assertLabelsAreAlike(titles: List<String>) {
        val labels = titles.map {
            layoutOf(compose.onNode(hasText(it) and hasAnyAncestor(isSelectable()), useUnmergedTree = true))
        }
        labels.forEach {
            val asItsStyleSays =
                TextMeasurer(
                    it.layoutInput.fontFamilyResolver,
                    LocaleList("pt-PT"),
                    it.layoutInput.density,
                    it.layoutInput.layoutDirection
                ).measure(it.layoutInput.text, it.layoutInput.style)
            assertEquals("${it.layoutInput.text} was made smaller", asItsStyleSays.size.width, it.size.width)
        }
        assertEquals("$titles", 1, labels.map { it.layoutInput.style.fontSize }.distinct().size)
    }

    @Test
    @Config(qualifiers = "pt-rPT-w360dp-h800dp", fontScale = 2f)
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    fun allLabelsHaveOneSizeEvenIfOneIsLong() {
        showShell()
        assertLabelsAreAlike(listOf("Hoje", "Dinheiro", "Património", "Plano", "Mais"))
    }

    @Test
    @Config(qualifiers = "pt-rPT-w700dp-h800dp", fontScale = 2f)
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    fun allLabelsOfTheRailHaveOneSizeToo() {
        showShell()
        assertLabelsAreAlike(listOf("Hoje", "Dinheiro", "Património", "Plano", "Mais"))
    }

    /** Not every phone can hyphenate: Android 8 has no patterns for it on the emulator, in any language. */
    @Test
    @Config(qualifiers = "pt-rPT-w360dp-h800dp", fontScale = 2f)
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    fun noTitleIsBrokenInsideAWord() {
        var title by mutableStateOf("")
        compose.setContent { NorviqTheme { ScreenFrame(title, onBack = {}) {} } }
        val titles = AppDestination.entries.map { compose.activity.getString(it.title) }
        assertTrue("$titles", "Dimensionamento terminal" in titles)

        val broken = titles.filter { next ->
            title = next
            compose.waitForIdle()
            val layout = layoutOf(compose.onNode(hasText(next) and isHeading()))
            (0 until layout.lineCount - 1).any { !next[layout.getLineEnd(it) - 1].isWhitespace() }
        }

        assertEquals(emptyList<String>(), broken)
    }

    // State of the screens.

    private inner class Counter(private val destination: AppDestination) : ViewModel() {
        var count by mutableIntStateOf(0)

        override fun onCleared() {
            cleared += destination
        }
    }

    @Composable
    private fun Counting(
        destination: AppDestination,
        onBack: () -> Unit = {},
        model: Counter = viewModel { Counter(destination) }
    ) {
        var onScreen by rememberSaveable { mutableIntStateOf(0) }
        Column {
            TextButton({ onScreen++ }) { Text("$destination on screen $onScreen") }
            TextButton({ model.count++ }) { Text("$destination in view model ${model.count}") }
            TextButton(onBack) { Text("Leave") }
        }
    }

    @Composable
    private fun CountingShell() = NorviqTheme {
        TabShell("0.1.0", null) { destination, onBack -> Counting(destination, onBack) }
    }

    private fun count(destination: AppDestination) {
        compose.onNodeWithText("$destination on screen 0").performClick()
        compose.onNodeWithText("$destination in view model 0").performClick()
    }

    private fun assertCounted(destination: AppDestination, onScreen: Int, inViewModel: Int) {
        compose.waitForIdle()
        compose.onNodeWithText("$destination on screen $onScreen").assertExists()
        compose.onNodeWithText("$destination in view model $inViewModel").assertExists()
    }

    @Test
    fun aScreenIsAsItWasAfterAnotherTab() {
        compose.setContent { CountingShell() }
        open("Plan", "Tax strategy")
        count(AppDestination.TAX)
        open("More", "Reports")
        count(AppDestination.REPORTS)

        tab("Plan").performClick()
        assertCounted(AppDestination.TAX, 1, 1)
        tab("More").performClick()
        assertCounted(AppDestination.REPORTS, 1, 1)
        assertEquals(emptyList<AppDestination>(), cleared)
    }

    /** Whoever is quick, or uses a switch, presses before the screen has faded in. */
    @Test
    fun aScreenCanBeUsedWhileItFadesIn() {
        compose.setContent { CountingShell() }
        tab("Plan").performClick()
        compose.waitForIdle()
        compose.mainClock.autoAdvance = false
        row("Tax strategy").performScrollTo().performClick()
        compose.mainClock.advanceTimeBy(100)
        compose.waitForIdle()

        compose.onNodeWithText("TAX on screen 0").performSemanticsAction(SemanticsActions.OnClick)
        compose.onNodeWithText("TAX in view model 0").performSemanticsAction(SemanticsActions.OnClick)
        compose.mainClock.autoAdvance = true

        assertCounted(AppDestination.TAX, 1, 1)
    }

    @Test
    fun aScreenThatWasLeftBeginsAnew() {
        compose.setContent { CountingShell() }
        open("Plan", "Tax strategy")
        count(AppDestination.TAX)
        back()
        compose.waitForIdle()
        assertEquals(listOf(AppDestination.TAX), cleared)

        row("Tax strategy").performScrollTo().performClick()

        assertCounted(AppDestination.TAX, 0, 0)
    }

    /** A link leads to another screen of a tab that is not open. */
    @Test
    fun whatATargetReplacesIsCleared() {
        var stacks by mutableStateOf(TabStacks().tap(AppTab.PLAN).push(AppDestination.TAX))
        compose.setContent {
            NorviqTheme { rememberEntries(stacks) { if (it is Destination) Counting(it.destination) }.last().Content() }
        }
        count(AppDestination.TAX)
        stacks = stacks.tap(AppTab.MORE)
        compose.waitForIdle()
        assertEquals(emptyList<AppDestination>(), cleared)

        stacks = stacks.open(NavigationTarget(AppTab.PLAN, listOf(AppDestination.GOALS)))

        assertCounted(AppDestination.GOALS, 0, 0)
        assertEquals(listOf(AppDestination.TAX), cleared)
    }

    @Test
    fun aScreenThatIsOpenTwiceHasTwoStates() {
        var stacks by mutableStateOf(TabStacks().push(AppDestination.TAX))
        compose.setContent {
            NorviqTheme { rememberEntries(stacks) { if (it is Destination) Counting(it.destination) }.last().Content() }
        }
        count(AppDestination.TAX)

        stacks = stacks.push(AppDestination.GOALS)
        compose.waitForIdle()
        stacks = stacks.push(AppDestination.TAX)
        assertCounted(AppDestination.TAX, 0, 0)

        stacks = stacks.back().back()
        assertCounted(AppDestination.TAX, 1, 1)
    }

    /** An entry is made once and stays, while the shell can be given another lambda. */
    @Test
    fun aScreenThatStaysFollowsTheLatestLambda() {
        val before: @Composable (NorviqRoute) -> Unit = { Text("before") }
        val after: @Composable (NorviqRoute) -> Unit = { Text("after") }
        var isLater by mutableStateOf(false)
        compose.setContent {
            NorviqTheme { rememberEntries(TabStacks(), if (isLater) after else before).last().Content() }
        }
        compose.onNodeWithText("before").assertExists()

        isLater = true

        compose.onNodeWithText("after").assertExists()
    }

    /** Their view models are in the activity here, and have no part in this. */
    @Test
    fun everyStackIsBackWithItsScreens() {
        val restoration = StateRestorationTester(compose)
        restoration.setContent { CountingShell() }
        open("Plan", "Tax strategy")
        compose.onNodeWithText("TAX on screen 0").performClick()
        open("More", "Reports")
        compose.onNodeWithText("REPORTS on screen 0").performClick()

        restoration.emulateSavedInstanceStateRestore()

        tab("More").assertIsSelected()
        compose.onNodeWithText("REPORTS on screen 1").assertExists()
        tab("Plan").performClick()
        compose.waitForIdle()
        compose.onNodeWithText("TAX on screen 1").assertExists()
    }

    // The version at the bottom of More.

    private fun showMore(onOpenDebugMenu: (() -> Unit)?) = compose.setContent {
        NorviqTheme {
            MoreHubScreen(HubAccount(null, "?"), MoreHubModel.sections(false, false), "0.1.0", {}, onOpenDebugMenu)
        }
    }

    private val version get() = compose.onNodeWithText("Version 0.1.0").performScrollTo()

    @Test
    fun aLongPressOnTheVersionOpensTheMenu() {
        var opened = 0
        showMore { opened++ }

        version.performTouchInput { longClick() }
        assertEquals(1, opened)
        // What a screen reader does.
        version.performSemanticsAction(SemanticsActions.OnLongClick)
        assertEquals(2, opened)
        version.performClick()
        assertEquals("Not by a tap", 2, opened)
        version.assertHeightIsAtLeast(48.dp)
    }

    @Test
    fun aReleaseShowsNothingButTheVersion() {
        showMore(null)

        val shown = version.fetchSemanticsNode().config
        assertNull(shown.getOrNull(SemanticsActions.OnLongClick))
        assertNull(shown.getOrNull(SemanticsActions.OnClick))
    }
}
