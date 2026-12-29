package org.norviq.app.ui

import android.os.Bundle
import android.os.Parcel
import android.view.KeyEvent
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.click
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.createSavedStateHandle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotSame
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.norviq.app.ALICE
import org.norviq.app.FakeSession
import org.norviq.app.FakeSettings
import org.norviq.app.MainUiState
import org.norviq.app.MainViewModel
import org.norviq.app.Phase
import org.norviq.app.SKIP_SPLASH
import org.norviq.app.sessionOf
import org.norviq.app.start.AppData
import org.norviq.app.start.SessionAccess
import org.norviq.app.start.SplashTime
import org.norviq.core.common.AppEnvironment
import org.norviq.core.common.AppLanguage
import org.norviq.core.common.Appearance
import org.norviq.core.designsystem.theme.NorviqTheme
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.android.controller.ActivityController

private const val HALF_THE_FADE = 200L
private const val TYPED = "typed-by-the-user"
private const val SEARCHED = "searched-by-the-user"

/** As Android keeps it while there is no process. */
internal fun Bundle.toBytes(): ByteArray {
    val parcel = Parcel.obtain()
    parcel.writeBundle(this)
    return parcel.marshall().also { parcel.recycle() }
}

internal fun ByteArray.toBundle(): Bundle? {
    val parcel = Parcel.obtain()
    parcel.unmarshall(this, 0, size)
    parcel.setDataPosition(0)
    return parcel.readBundle(NorviqAppTest::class.java.classLoader).also { parcel.recycle() }
}

@RunWith(RobolectricTestRunner::class)
class NorviqAppTest {
    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()
    private val pressed = mutableListOf<String>()
    private var state by mutableStateOf(phase(Phase.STORE_ERROR))

    /** As a screen would have one, signed in or signed out. */
    class Portfolio(val saved: SavedStateHandle) : ViewModel() {
        var isCleared = false

        override fun onCleared() {
            isCleared = true
        }
    }

    private lateinit var portfolio: Portfolio

    /** What a screen keeps without a view model. */
    private lateinit var typed: String

    /** The same two on the signed-out screen. */
    private lateinit var form: Portfolio
    private lateinit var typedToSignIn: String
    private val focus = FocusRequester()
    private var isFocused = false

    /** For each time the signed-out screen was drawn: whose it is, and whether it was on its way out. */
    private val drawnToSignIn = mutableListOf<Pair<Portfolio, Boolean>>()

    private fun phase(phase: Phase, sessionId: String? = null, visit: String = "v1") = MainUiState(
        phase,
        Appearance.SYSTEM,
        AppLanguage.ENGLISH,
        AppEnvironment.LOCAL,
        sessionId = sessionId,
        visit = visit
    )

    private fun signedInAs(name: String) = phase(Phase.SIGNED_IN, "session of $name")

    private fun ComponentActivity.showTheApp() = setContent {
        NorviqTheme {
            NorviqApp(
                state = state,
                onReadAgain = { pressed += "again" },
                onSignOut = { pressed += "sign out" },
                onClearAppData = { pressed += "clear" },
                signedOut = { isLeaving -> SignedOut(isLeaving) },
                signedIn = { SignedIn() }
            )
        }
    }

    @Composable
    private fun SignedIn(current: Portfolio = viewModel { Portfolio(createSavedStateHandle()) }) {
        var text by rememberSaveable { mutableStateOf("") }
        val shown = text
        SideEffect {
            portfolio = current
            typed = shown
        }
        Column {
            TextButton(
                onClick = {
                    pressed += "portfolio"
                    text += TYPED
                    current.saved[SEARCHED] = current.saved.get<String>(SEARCHED).orEmpty() + SEARCHED
                }
            ) { Text("Portfolio") }
            // Unlike a button, this can have the focus on a touch screen, as a text field can.
            Box(Modifier.size(1.dp).focusRequester(focus).onFocusChanged { isFocused = it.isFocused }.focusable())
        }
    }

    @Composable
    private fun SignedOut(isLeaving: Boolean, current: Portfolio = viewModel { Portfolio(createSavedStateHandle()) }) {
        var text by rememberSaveable { mutableStateOf("") }
        val shown = text
        SideEffect {
            form = current
            typedToSignIn = shown
            drawnToSignIn += current to isLeaving
        }
        Column {
            Text("Signed out")
            TextButton(
                onClick = {
                    text += TYPED
                    current.saved[SEARCHED] = SEARCHED
                }
            ) { Text("E-mail") }
        }
    }

    @Before
    fun showTheApp() {
        compose.activityRule.scenario.onActivity { it.showTheApp() }
    }

    private fun positionOf(text: String): Offset =
        compose.onNodeWithText(text).performScrollTo().fetchSemanticsNode().boundsInRoot.center

    /** Goes on to [next] and stops in the middle of the fade. */
    private fun fadeHalfwayTo(next: MainUiState) {
        compose.mainClock.autoAdvance = false
        compose.runOnUiThread { state = next }
        // Compose has to hear of it before the time goes on.
        compose.waitForIdle()
        compose.mainClock.advanceTimeBy(HALF_THE_FADE)
        compose.waitForIdle()
        val text = if (next.phase == Phase.SIGNED_IN) "Portfolio" else "Signed out"
        compose.onNodeWithText(text).assertExists("The fade has not begun")
    }

    private fun finishTheFade() {
        compose.mainClock.autoAdvance = true
        compose.waitForIdle()
    }

    /** By their places, as a finger does it: whatever is there gets the tap. */
    @Test
    fun aScreenThatFadesOutTakesNoTaps() {
        val buttons = listOf("Try again", "Sign out").map(::positionOf)

        fadeHalfwayTo(signedInAs("Alice"))
        buttons.forEach { compose.onRoot().performTouchInput { click(it) } }
        // What a screen reader would press.
        compose.onNodeWithText("Sign out").assertDoesNotExist()
        finishTheFade()
        assertEquals(emptyList<String>(), pressed)

        val button = compose.onNodeWithText("Portfolio").fetchSemanticsNode().boundsInRoot.center
        fadeHalfwayTo(phase(Phase.SIGNED_OUT))
        compose.onRoot().performTouchInput { click(button) }
        finishTheFade()
        assertEquals("Whichever screen it is", emptyList<String>(), pressed)
    }

    @Test
    fun aPressThatBeganBeforeTheFadeIsDropped() {
        val button = positionOf("Sign out")
        compose.onRoot().performTouchInput { down(button) }

        fadeHalfwayTo(signedInAs("Alice"))
        compose.onRoot().performTouchInput { up() }
        finishTheFade()

        assertEquals(emptyList<String>(), pressed)
    }

    @Test
    fun theScreenThatFadesInCanBePressedAtOnce() {
        fadeHalfwayTo(signedInAs("Alice"))
        compose.onNodeWithText("Portfolio").performTouchInput { click() }
        finishTheFade()

        assertEquals(listOf("portfolio"), pressed)
    }

    /** A dialog is a window of its own, above whatever keeps taps from the screen. */
    @Test
    fun theQuestionWhetherToClearTheDataGoesAsSoonAsTheSessionIsThere() {
        compose.runOnUiThread { state = state.copy(signOutFailed = true) }
        compose.onNodeWithText("Clear app data").performScrollTo().performClick()
        compose.onNodeWithText("Clear app data?").assertExists()

        fadeHalfwayTo(signedInAs("Alice"))

        compose.onNodeWithText("Clear app data?").assertDoesNotExist()
        finishTheFade()
        assertEquals(emptyList<String>(), pressed)
    }

    @Test
    fun aViewModelServesOneSessionOnly() {
        compose.runOnUiThread { state = signedInAs("Alice") }
        compose.onNodeWithText("Portfolio").performClick()
        compose.waitForIdle()
        val hers = portfolio
        assertEquals(TYPED, typed)

        compose.runOnUiThread { state = signedInAs("Bob") }
        compose.waitForIdle()

        assertNotSame(hers, portfolio)
        assertEquals(true, hers.isCleared)
        assertEquals("", typed)
        assertEquals(false, portfolio.isCleared)

        val his = portfolio
        compose.runOnUiThread { state = phase(Phase.SIGNED_OUT) }
        compose.waitForIdle()
        assertEquals(true, his.isCleared)
    }

    /** Turning the phone, or another language. */
    @Test
    fun aViewModelOutlivesItsActivity() {
        compose.runOnUiThread { state = signedInAs("Alice") }
        compose.waitForIdle()
        val before = portfolio

        compose.activityRule.scenario.recreate()
        showTheApp()
        compose.waitForIdle()

        assertSame(before, portfolio)
        assertEquals(false, portfolio.isCleared)
    }

    /** An e-mail and a password are typed there. */
    @Test
    fun aViewModelServesOneVisitToTheSignedOutScreenOnly() {
        show(phase(Phase.SIGNED_OUT))
        compose.onNodeWithText("E-mail").performClick()
        compose.waitForIdle()
        val first = form
        assertEquals(TYPED, typedToSignIn)

        show(signedInAs("Alice"))
        assertTrue(first.isCleared)
        val meanwhile = saved()
        assertFalse(meanwhile.has(TYPED) || meanwhile.has(SEARCHED))

        show(phase(Phase.SIGNED_OUT, visit = "v2"))
        assertNotSame(first, form)
        assertFalse(form.isCleared)
        assertEquals("", typedToSignIn)
    }

    private fun typeOnTheSignedOutScreen(): Portfolio {
        show(phase(Phase.SIGNED_OUT))
        compose.onNodeWithText("E-mail").performClick()
        compose.waitForIdle()
        assertEquals(TYPED, typedToSignIn)
        return form
    }

    private fun assertNothingIsLeftOf(first: Portfolio) {
        val wasCleared = first.isCleared
        show(phase(Phase.SIGNED_OUT, visit = "v2"))
        assertNotSame("The form of the person before", first, form)
        assertEquals(null, form.saved.get<String>(SEARCHED))
        assertEquals("", typedToSignIn)
        assertTrue("It has to go before the next visit too", wasCleared)
    }

    /** The phone is turned just as the user has signed in. */
    @Test
    fun aVisitEndsThoughItsActivityIsMadeAnewDuringTheFade() {
        val first = typeOnTheSignedOutScreen()

        fadeHalfwayTo(signedInAs("Alice"))
        compose.activityRule.scenario.recreate()
        showTheApp()
        finishTheFade()

        assertNothingIsLeftOf(first)
    }

    /** The user signs in with the browser in front of the app, and Android makes the activity anew behind it. */
    @Test
    fun aVisitEndsThoughOnlyTheNextActivitySeesTheSession() {
        val first = typeOnTheSignedOutScreen()

        compose.activityRule.scenario.moveToState(Lifecycle.State.CREATED)
        compose.activityRule.scenario.recreate()
        // A stopped activity on a phone draws nothing, but this one would. So it hears of it when it is gone.
        state = signedInAs("Alice")
        compose.activityRule.scenario.moveToState(Lifecycle.State.RESUMED)
        showTheApp()
        compose.waitForIdle()

        assertNothingIsLeftOf(first)
    }

    @Test
    fun aVisitEndsWithASessionShorterThanTheFade() {
        val first = typeOnTheSignedOutScreen()

        fadeHalfwayTo(signedInAs("Alice"))
        fadeHalfwayTo(phase(Phase.SIGNED_OUT, visit = "v2"))
        finishTheFade()

        assertNothingIsLeftOf(first)
    }

    /** They signed in and out while the app had no time to draw. */
    @Test
    fun aVisitEndsWithASessionThatWasNeverShown() {
        val first = typeOnTheSignedOutScreen()

        show(phase(Phase.SIGNED_OUT, visit = "v2"))

        assertNothingIsLeftOf(first)
        val after = saved()
        assertFalse(after.has(TYPED) || after.has(SEARCHED))
    }

    @Test
    fun aVisitEndsBehindTheSplash() {
        val first = typeOnTheSignedOutScreen()

        show(phase(Phase.SPLASH))
        show(phase(Phase.SIGNED_OUT, visit = "v2"))

        assertNothingIsLeftOf(first)
    }

    /** With the browser in front of the app, and Android has made the activity anew behind it. */
    @Test
    fun aVisitEndsThoughNoActivitySeesTheSession() {
        val first = typeOnTheSignedOutScreen()

        compose.activityRule.scenario.moveToState(Lifecycle.State.CREATED)
        compose.activityRule.scenario.recreate()
        state = phase(Phase.SIGNED_OUT, visit = "v2")
        compose.activityRule.scenario.moveToState(Lifecycle.State.RESUMED)
        showTheApp()
        compose.waitForIdle()

        assertNothingIsLeftOf(first)
    }

    /**
     * Drawn state by state, as the view model gives them. By itself this screen cannot tell a sign-in that is about to
     * show from one that is over: both begin with another visit. So the states must not have that step.
     * `NextVisitTest.aSignInDoesNotShowTheNextVisitOnItsWay` is what holds the case of flows that lag.
     */
    @Test
    fun aSignInShowsNoEmptyFormOnItsWay() {
        val session = FakeSession()
        val access = SessionAccess(session, session, session, MainScope())
        access.read()
        val saved = SavedStateHandle(mapOf(SKIP_SPLASH to true))
        val main = MainViewModel(saved, "debug", access, FakeSettings(), SplashTime(), AppData { true })
        compose.waitForIdle()
        val given = mutableListOf<MainUiState>()

        @Suppress("InjectDispatcher")
        val watching = CoroutineScope(Dispatchers.Unconfined).launch { main.state.collect { given += it } }
        show(given.single())
        compose.waitForIdle()
        val first = form

        compose.runOnUiThread { runBlocking { session.write(sessionOf(ALICE)) } }
        compose.waitForIdle()
        watching.cancel()
        compose.mainClock.autoAdvance = false
        given.forEach {
            compose.runOnUiThread { state = it }
            compose.mainClock.advanceTimeByFrame()
            compose.waitForIdle()
        }
        finishTheFade()

        assertEquals(setOf(first to false, first to true), drawnToSignIn.toSet())
        compose.onNodeWithText("Portfolio").assertExists()
    }

    /** To take away windows of its own, such as a sheet. */
    @Test
    fun theSignedOutScreenKnowsWhenItLeaves() {
        listOf(signedInAs("Alice"), phase(Phase.STORE_ERROR), phase(Phase.SPLASH)).forEach { next ->
            show(phase(Phase.SIGNED_OUT))
            assertEquals("$next", setOf(false), drawnToSignIn.map { it.second }.toSet())
            drawnToSignIn.clear()

            compose.mainClock.autoAdvance = false
            compose.runOnUiThread { state = next }
            compose.waitForIdle()
            compose.mainClock.advanceTimeBy(HALF_THE_FADE)
            compose.waitForIdle()

            assertEquals("$next", setOf(true), drawnToSignIn.map { it.second }.toSet())
            finishTheFade()
            drawnToSignIn.clear()
        }
    }

    /** Its view models hold what the user owns. Nothing finds them again, but they would stay in memory. */
    @Test
    fun aSessionIsClearedThoughItsActivityIsMadeAnewDuringTheFade() {
        show(signedInAs("Alice"))
        val hers = portfolio

        fadeHalfwayTo(phase(Phase.SIGNED_OUT))
        compose.activityRule.scenario.recreate()
        showTheApp()
        finishTheFade()

        assertTrue(hers.isCleared)
    }

    @Test
    fun aSessionWithoutAnIdIsNotTakenForAVisit() {
        val first = typeOnTheSignedOutScreen()

        show(phase(Phase.SIGNED_IN, ""))

        assertNothingIsLeftOf(first)
    }

    @Test
    fun aViewModelOfTheSignedOutScreenOutlivesItsActivity() {
        show(phase(Phase.SIGNED_OUT))
        compose.onNodeWithText("E-mail").performClick()
        compose.waitForIdle()
        val before = form

        compose.activityRule.scenario.recreate()
        showTheApp()
        compose.waitForIdle()

        assertSame(before, form)
        assertFalse(form.isCleared)
        assertEquals(TYPED, typedToSignIn)
    }

    /** What Android would keep of the activity if it ended the process now. */
    private fun saved(): ByteArray {
        val state = Bundle()
        compose.activityRule.scenario.onActivity {
            InstrumentationRegistry.getInstrumentation().callActivityOnSaveInstanceState(it, state)
            // Saving stops it.
            (it.lifecycle as LifecycleRegistry).currentState = Lifecycle.State.RESUMED
        }
        return state.toBytes()
    }

    private fun ByteArray.has(text: String) =
        String(this, Charsets.UTF_16LE).contains(text) || String(this, Charsets.UTF_8).contains(text)

    /** Shows the app in an activity made from nothing but [saved]. It begins as the app does: with nothing known. */
    private fun startAgainFrom(saved: ByteArray): ActivityController<ComponentActivity> {
        state = phase(Phase.SPLASH)
        val activity = Robolectric.buildActivity(ComponentActivity::class.java).setup(saved.toBundle())
        activity.get().showTheApp()
        compose.waitForIdle()
        return activity
    }

    private fun ActivityController<*>.saved() = Bundle().also { saveInstanceState(it) }.toBytes()

    private fun ActivityController<*>.end() = pause().stop().destroy()

    private fun show(next: MainUiState) {
        compose.runOnUiThread { state = next }
        compose.waitForIdle()
    }

    /** The enum's hash differs in every process, and a key made of it with it. Only a device can show that. */
    @Test
    fun aSessionFindsItsScreensAgainInTheNextProcess() {
        show(signedInAs("Alice"))
        compose.onNodeWithText("Portfolio").performClick()
        val hers = saved()

        compose.activityRule.scenario.close()

        val second = startAgainFrom(hers)
        // Android can end this process too, before the session is read.
        val unread = second.saved()
        second.end()
        val third = startAgainFrom(unread)
        show(phase(Phase.STORE_ERROR))
        show(signedInAs("Alice"))

        assertEquals(TYPED, typed)
        assertEquals(SEARCHED, portfolio.saved.get<String>(SEARCHED))
        third.end()
    }

    @Test
    fun theSignedOutScreenFindsWhatWasTypedInTheNextProcess() {
        show(phase(Phase.SIGNED_OUT))
        compose.onNodeWithText("E-mail").performClick()
        val before = saved()
        compose.activityRule.scenario.close()

        val activity = startAgainFrom(before)
        show(phase(Phase.SIGNED_OUT))

        assertEquals(TYPED, typedToSignIn)
        assertEquals(SEARCHED, form.saved.get<String>(SEARCHED))
        activity.end()
    }

    /** The process ended while somebody was signed in, and the next one begins after they have signed out. */
    @Test
    fun theNextVisitFindsNothingInTheNextProcess() {
        show(phase(Phase.SIGNED_OUT))
        compose.onNodeWithText("E-mail").performClick()
        val before = saved()
        compose.activityRule.scenario.close()

        val activity = startAgainFrom(before)
        show(phase(Phase.SIGNED_OUT, visit = "v2"))
        val after = activity.saved()

        assertEquals("", typedToSignIn)
        assertEquals(null, form.saved.get<String>(SEARCHED))
        assertFalse(after.has(TYPED) || after.has(SEARCHED))
        activity.end()
    }

    /** The process ended just as the session was saved, before the app could show it. */
    @Test
    fun whatWasTypedToSignInIsNotKeptForTheSession() {
        show(phase(Phase.SIGNED_OUT))
        compose.onNodeWithText("E-mail").performClick()
        val before = saved()
        assertTrue(before.has(TYPED) && before.has(SEARCHED))

        val activity = startAgainFrom(before)
        show(signedInAs("Alice"))
        val after = activity.saved()

        assertFalse(after.has(TYPED) || after.has(SEARCHED))
        activity.end()
    }

    @Test
    fun nothingOfASessionThatEndedIsSaved() {
        listOf(phase(Phase.SIGNED_OUT), signedInAs("Bob")).forEach { next ->
            show(signedInAs("Alice"))
            compose.onNodeWithText("Portfolio").performClick()
            val before = saved()
            assertTrue(before.has(TYPED) && before.has(SEARCHED))

            fadeHalfwayTo(next)
            val meanwhile = saved()
            finishTheFade()
            val after = saved()

            listOf("meanwhile" to meanwhile, "after" to after).forEach { (time, saved) ->
                assertEquals(
                    "$time ${next.phase}",
                    emptyList<String>(),
                    listOf(TYPED, SEARCHED).filter {
                        saved.has(it)
                    }
                )
            }
            show(phase(Phase.SIGNED_OUT))
        }
    }

    /** It ended while the app was not running, so the app has never seen it. */
    @Test
    fun nothingOfASessionThatEndedMeanwhileIsKept() {
        listOf(phase(Phase.SIGNED_OUT), signedInAs("Bob")).forEach { next ->
            show(signedInAs("Alice"))
            compose.onNodeWithText("Portfolio").performClick()
            val hers = saved()

            val activity = startAgainFrom(hers)
            show(next)
            val after = activity.saved()

            assertFalse("$next", after.has(TYPED) || after.has(SEARCHED))
            activity.end()
        }
    }

    @Test
    fun aKeyIsNotLostInAScreenThatFadesOut() {
        show(signedInAs("Alice"))
        compose.runOnUiThread { focus.requestFocus() }
        compose.waitForIdle()
        assertTrue(isFocused)

        fadeHalfwayTo(phase(Phase.SIGNED_OUT))

        assertFalse(isFocused)
        compose.runOnUiThread {
            val key = KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_F5)
            assertFalse("It is left to Android", compose.activity.dispatchKeyEvent(key))
            focus.requestFocus()
        }
        compose.waitForIdle()
        assertFalse("Nor can it come back", isFocused)
        finishTheFade()
    }

    @Test
    fun theScreenThatFadesInCanHaveTheFocusAtOnce() {
        fadeHalfwayTo(signedInAs("Alice"))
        compose.runOnUiThread { focus.requestFocus() }
        compose.waitForIdle()
        assertTrue(isFocused)

        finishTheFade()
        assertTrue("And keeps it", isFocused)
    }
}
