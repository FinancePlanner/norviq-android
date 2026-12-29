package org.norviq.app

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModelStore
import app.cash.turbine.TurbineTestContext
import app.cash.turbine.test
import java.io.IOException
import java.security.ProviderException
import java.util.Optional
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kotlinx.coroutines.withContext
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.norviq.app.Phase.SIGNED_IN
import org.norviq.app.Phase.SIGNED_OUT
import org.norviq.app.Phase.SPLASH
import org.norviq.app.Phase.STORE_ERROR
import org.norviq.app.start.AppData
import org.norviq.app.start.IdentityNote
import org.norviq.app.start.SessionAccess
import org.norviq.app.start.SessionIdentity
import org.norviq.app.start.SplashTime
import org.norviq.core.common.AppEnvironment
import org.norviq.core.common.AppEnvironment.LOCAL
import org.norviq.core.common.AppEnvironment.STAGING
import org.norviq.core.common.AppLanguage
import org.norviq.core.common.Appearance
import org.robolectric.RobolectricTestRunner

/** Robolectric is here for the log alone. */
@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
class MainViewModelTest {
    @get:Rule
    val folder = TemporaryFolder()
    private val dispatcher = StandardTestDispatcher()
    private val scope = TestScope(dispatcher)
    private val settings = FakeSettings()
    private val analytics = FakeAnalytics()
    private val splash = SplashTime()
    private var timesCleared = 0

    /** Whether Android agrees to clear the app's data. */
    private var canBeCleared = true

    @Before
    fun replaceMain() = Dispatchers.setMain(dispatcher)

    @After
    fun restoreMain() = Dispatchers.resetMain()

    /** The app as it starts: the session is read, and the view model comes with the first screen. */
    private fun start(session: FakeSession, buildType: String = "debug", skipSplash: Boolean? = null): MainViewModel {
        val access = SessionAccess(session, session, session, scope.backgroundScope)
        access.read()
        return viewModel(access, buildType, skipSplash)
    }

    private fun viewModel(access: SessionAccess, buildType: String = "debug", skipSplash: Boolean? = null) =
        MainViewModel(
            saved = SavedStateHandle(if (skipSplash == null) emptyMap() else mapOf(SKIP_SPLASH to skipSplash)),
            buildType = buildType,
            session = access,
            settings = settings,
            splash = splash,
            appData = AppData {
                timesCleared++
                canBeCleared
            }
        )

    private val MainViewModel.phase get() = state.value.phase

    /** All that the splash hears of it is which visit it is. */
    private suspend fun TurbineTestContext<MainUiState>.assertHasRead() =
        assertEquals(SPLASH to "visit 1", awaitItem().run { phase to visit })

    @Test
    fun withoutASessionTheSplashEndsAfterTwoSeconds() = scope.runTest {
        start(FakeSession()).state.test {
            assertEquals(MainUiState(SPLASH, Appearance.SYSTEM, AppLanguage.ENGLISH, AppEnvironment.LOCAL), awaitItem())
            assertHasRead()
            advanceTimeBy(1_999)
            expectNoEvents()
            advanceTimeBy(2)
            assertEquals(
                MainUiState(SIGNED_OUT, Appearance.SYSTEM, AppLanguage.ENGLISH, LOCAL, visit = "visit 1"),
                awaitItem()
            )
        }
    }

    @Test
    fun withASessionTheUserIsSignedInAfterTheSplash() = scope.runTest {
        val session = FakeSession(sessionOf(ALICE))
        start(session).state.test {
            assertEquals(SPLASH, awaitItem().phase)
            assertHasRead()
            advanceTimeBy(1_999)
            expectNoEvents()
            assertEquals(SIGNED_IN, awaitItem().phase)
        }
        assertEquals("Read once", 1, session.reads)
    }

    @Test
    fun onlyADebugBuildSkipsTheSplash() = scope.runTest {
        listOf(
            Triple("debug", true, SIGNED_OUT),
            Triple("debug", false, SPLASH),
            Triple("debug", null, SPLASH),
            Triple("beta", true, SPLASH),
            Triple("release", true, SPLASH)
        ).forEach { (buildType, skip, expected) ->
            val viewModel = start(FakeSession(), buildType, skip)
            runCurrent()
            assertEquals("$buildType, $skip", expected, viewModel.phase)
        }
    }

    /** Going back ends the activity before Android 12, and opening the app again makes a new view model. */
    @Test
    fun theSplashIsShownOnceForEachStartOfTheApp() = scope.runTest {
        val session = FakeSession()
        val access = SessionAccess(session, session, session, backgroundScope).also { it.read() }
        viewModel(access)
        advanceTimeBy(2_001)

        val second = viewModel(access)
        runCurrent()

        assertEquals(SIGNED_OUT, second.phase)
    }

    @Test
    fun aSlowStoreIsAdmittedOnceTheSplashHasHadItsTime() = scope.runTest {
        val session = FakeSession(sessionOf(ALICE)).apply { readMillis = 7_000 }
        val viewModel = start(session)
        advanceTimeBy(1_999)
        assertFalse(viewModel.state.value.isSlow)

        advanceTimeBy(2)
        assertEquals(SPLASH, viewModel.phase)
        assertTrue(viewModel.state.value.isSlow)

        advanceTimeBy(5_000)
        assertEquals(SIGNED_IN, viewModel.phase)
        assertFalse(viewModel.state.value.isSlow)
    }

    @Test
    fun aSessionTheServerEndsSignsOutAndIsForgottenOnce() = scope.runTest {
        val session = FakeSession(sessionOf(ALICE))
        val note = IdentityNote(folder.root.resolve("note"))
        val identity = SessionIdentity(analytics, session, session, note, OneDispatcher(dispatcher))
        backgroundScope.launch { identity.follow() }
        val viewModel = start(session, skipSplash = true)
        runCurrent()
        assertEquals(SIGNED_IN, viewModel.phase)

        session.invalidate()
        runCurrent()

        assertEquals(SIGNED_OUT, viewModel.phase)
        assertEquals(listOf("identify $ALICE", "reset"), analytics.calls)
    }

    /** Nothing keeps the announcement for whoever comes later, and somebody can be in again by then. */
    @Test
    fun aLateAnnouncementDoesNotSignTheNextUserOut() = scope.runTest {
        val session = FakeSession(sessionOf(ALICE))
        val viewModel = start(session, skipSplash = true)
        runCurrent()

        session.invalidate()
        session.write(sessionOf(BOB))
        runCurrent()

        assertEquals(SIGNED_IN, viewModel.phase)
    }

    @Test
    fun aStoreThatCannotBeReadIsAnErrorTheUserCanSignOutOf() = scope.runTest {
        val session = FakeSession(sessionOf(ALICE)).apply { readFailure = ProviderException("busy") }
        val viewModel = start(session)
        runCurrent()
        assertEquals("Not before the splash is over", SPLASH, viewModel.phase)
        advanceTimeBy(2_001)
        assertEquals(STORE_ERROR, viewModel.phase)

        viewModel.signOut()
        runCurrent()

        assertEquals(SIGNED_OUT, viewModel.phase)
        assertFalse(viewModel.state.value.isWorking)
    }

    @Test
    fun readingAgainStaysOnTheErrorUntilItWorks() = scope.runTest {
        val session = FakeSession(sessionOf(ALICE)).apply { readFailure = IOException("busy") }
        val viewModel = start(session, skipSplash = true)
        runCurrent()
        session.readMillis = 1_000

        viewModel.readAgain()
        viewModel.readAgain()
        runCurrent()
        assertEquals(STORE_ERROR, viewModel.phase)
        assertTrue(viewModel.state.value.isWorking)
        advanceTimeBy(1_001)
        assertEquals(STORE_ERROR, viewModel.phase)
        assertFalse(viewModel.state.value.isWorking)
        assertEquals("One at a time", 2, session.reads)

        session.readFailure = null
        viewModel.readAgain()
        advanceTimeBy(1_001)
        assertEquals(SIGNED_IN, viewModel.phase)
    }

    @Test
    fun aFailedSignOutOffersToClearTheData() = scope.runTest {
        val session =
            FakeSession(sessionOf(ALICE)).apply {
                readFailure = IOException("no such file")
                clearFailure = IOException("no such file")
            }
        val viewModel = start(session, skipSplash = true)
        runCurrent()
        assertFalse(viewModel.state.value.signOutFailed)

        viewModel.signOut()
        runCurrent()
        assertEquals(STORE_ERROR, viewModel.phase)
        assertTrue(viewModel.state.value.signOutFailed)
        assertFalse(viewModel.state.value.isWorking)
        assertEquals(0, timesCleared)

        viewModel.clearAppData()
        assertEquals(1, timesCleared)
    }

    /** Another activity can have ended the first session and begun the second before this one looks. */
    @Test
    fun theNextSessionIsNotTakenForTheOneBefore() = scope.runTest {
        val session = FakeSession(sessionOf(ALICE))
        val viewModel = start(session, skipSplash = true)
        runCurrent()
        assertEquals("session of $ALICE", viewModel.state.value.sessionId)

        session.clear()
        session.write(sessionOf(BOB))
        runCurrent()

        assertEquals(SIGNED_IN, viewModel.phase)
        assertEquals("session of $BOB", viewModel.state.value.sessionId)

        session.clear()
        runCurrent()
        assertNull(viewModel.state.value.sessionId)
    }

    @Test
    fun theAnnouncementAloneSignsOut() = scope.runTest {
        val session = FakeSession(sessionOf(ALICE))
        val viewModel = start(session, skipSplash = true)
        runCurrent()

        session.invalidateWithoutPublishing()
        runCurrent()

        assertEquals(SIGNED_OUT, viewModel.phase)
    }

    /** Alice on a phone that does not say what is in the store for [readMillis]. */
    private fun stuck(readMillis: Long) = FakeSession(sessionOf(ALICE)).apply { this.readMillis = readMillis }

    @Test
    fun aReadThatDoesNotEndIsAnErrorAfterFifteenSeconds() = scope.runTest {
        val session = stuck(readMillis = 60_000)
        val viewModel = start(session)
        advanceTimeBy(14_999)
        assertEquals(SPLASH, viewModel.phase)
        assertTrue(viewModel.state.value.isSlow)

        advanceTimeBy(2)
        assertEquals(STORE_ERROR, viewModel.phase)
        assertFalse("There is something to press", viewModel.state.value.isWorking)

        advanceTimeBy(45_000)
        assertEquals("It did end after all", SIGNED_IN, viewModel.phase)
        assertEquals(1, session.reads)
    }

    @Test
    fun readingAgainDoesNotHangBehindTheReadThatDoes() = scope.runTest {
        val session = stuck(readMillis = 50_000)
        val viewModel = start(session)
        advanceTimeBy(15_001)

        viewModel.readAgain()
        runCurrent()
        assertTrue(viewModel.state.value.isWorking)
        advanceTimeBy(15_001)
        assertEquals(STORE_ERROR, viewModel.phase)
        assertFalse(viewModel.state.value.isWorking)

        viewModel.readAgain()
        session.readFailure = IOException("busy")
        advanceTimeBy(15_001)
        assertFalse(viewModel.state.value.isWorking)
        advanceTimeBy(10_000)
        assertEquals("It ended, and badly", STORE_ERROR, viewModel.phase)
        session.readFailure = null
        session.readMillis = 0
        viewModel.readAgain()
        runCurrent()
        assertEquals("The next one is a new one", SIGNED_IN, viewModel.phase)
    }

    /** They were told that it failed. Then nothing may sign them out later. */
    @Test
    fun signingOutDoesNotHangBehindTheReadThatDoes() = scope.runTest {
        val session = stuck(readMillis = 60_000)
        val viewModel = start(session)
        advanceTimeBy(15_001)

        viewModel.signOut()
        runCurrent()
        assertTrue(viewModel.state.value.isWorking)
        advanceTimeBy(15_001)
        assertFalse(viewModel.state.value.isWorking)
        assertTrue(viewModel.state.value.signOutFailed)

        advanceTimeBy(60_000)
        assertEquals(SIGNED_IN, viewModel.phase)
        assertEquals(sessionOf(ALICE), session.read())
    }

    /** They left the screen while it was signing out, came back, and chose to try again. */
    @Test
    fun aSignOutIsNotStillWaitingWhenTheUserHasChosenOtherwise() = scope.runTest {
        val session = stuck(readMillis = 70_000)
        val access = SessionAccess(session, session, session, backgroundScope)
        val screen = ViewModelStore()
        val first = viewModel(access, skipSplash = true).also { screen.put("first", it) }
        access.read()
        advanceTimeBy(15_001)
        first.signOut()
        advanceTimeBy(1_000)
        screen.clear()

        val second = viewModel(access, skipSplash = true)
        runCurrent()
        assertEquals(STORE_ERROR, second.phase)
        second.readAgain()
        advanceTimeBy(100_000)

        assertEquals(SIGNED_IN, second.phase)
        assertEquals(sessionOf(ALICE), session.read())
    }

    @Test
    fun whoSignsOutDoesNotSeeTheSessionThatIsReadMeanwhile() = scope.runTest {
        val session = stuck(readMillis = 20_000).apply { clearMillis = 1_000 }
        val viewModel = start(session)
        advanceTimeBy(15_001)

        viewModel.state.test {
            assertEquals(STORE_ERROR, awaitItem().phase)
            viewModel.signOut()
            assertTrue(awaitItem().isWorking)
            assertEquals("It has been read", STORE_ERROR to "visit 1", awaitItem().run { phase to visit })
            assertEquals(SIGNED_OUT, awaitItem().phase)
        }
        assertNull(session.read())
    }

    @Test
    fun signingOutOnceMoreKeepsTheWayOutInSight() = scope.runTest {
        val session = FakeSession(sessionOf(ALICE)).apply {
            readFailure = IOException("busy")
            clearFailure = IOException("busy")
        }
        val viewModel = start(session, skipSplash = true)
        runCurrent()
        viewModel.signOut()
        runCurrent()
        canBeCleared = false
        viewModel.clearAppData()

        session.clearMillis = 1_000
        viewModel.signOut()
        runCurrent()

        val state = viewModel.state.value
        assertTrue(state.isWorking)
        assertTrue(state.signOutFailed)
        assertTrue(state.clearFailed)
    }

    @Test
    fun aRefusalToClearTheDataIsShown() = scope.runTest {
        val session = FakeSession(sessionOf(ALICE)).apply {
            readFailure = IOException("busy")
            clearFailure = IOException("busy")
        }
        val viewModel = start(session, skipSplash = true)
        runCurrent()
        canBeCleared = false
        viewModel.clearAppData()
        assertEquals("Not before signing out has failed", 0, timesCleared)
        viewModel.signOut()
        runCurrent()
        viewModel.clearAppData()
        runCurrent()
        assertTrue(viewModel.state.value.clearFailed)

        canBeCleared = true
        viewModel.clearAppData()
        runCurrent()
        assertFalse(viewModel.state.value.clearFailed)
    }

    /** The buttons for it can be pressed a last time just as the session has been read. */
    @Test
    fun aSessionThatWasReadIsNotThrownAway() = scope.runTest {
        val session = FakeSession(sessionOf(ALICE))
        val viewModel = start(session, skipSplash = true)
        runCurrent()

        viewModel.signOut()
        viewModel.clearAppData()
        runCurrent()

        assertEquals(SIGNED_IN, viewModel.phase)
        assertEquals(0, timesCleared)
    }

    @Test
    fun theSettingsAreFollowed() = scope.runTest {
        val viewModel = start(FakeSession(), skipSplash = true)
        settings.setAppearance(Appearance.DARK)
        settings.setLanguage(AppLanguage.PORTUGUESE_PT)
        runCurrent()

        assertEquals(
            MainUiState(SIGNED_OUT, Appearance.DARK, AppLanguage.PORTUGUESE_PT, LOCAL, visit = "visit 1"),
            viewModel.state.value
        )
    }

    /** Alice, on the first screen of hers. */
    private fun TestScope.signedIn(session: FakeSession): MainViewModel {
        val viewModel = start(session, skipSplash = true)
        runCurrent()
        assertEquals(SIGNED_IN, viewModel.phase)
        return viewModel
    }

    private val environment get() = settings.settings.value.environment

    @Test
    fun aSignedInUserCanSignOut() = scope.runTest {
        val session = FakeSession(sessionOf(ALICE)).apply { clearMillis = 1_000 }
        val viewModel = signedIn(session)

        viewModel.signOut(viewModel.state.value.sessionId)
        runCurrent()
        assertEquals("Until it has worked", SIGNED_IN, viewModel.phase)
        assertTrue(viewModel.state.value.isWorking)
        advanceTimeBy(1_001)

        assertEquals(SIGNED_OUT, viewModel.phase)
        assertFalse(viewModel.state.value.isWorking)
        assertFalse(viewModel.state.value.signOutFailed)
        assertNull(session.read())
    }

    /** The button of a screen that is on its way out can be pressed a last time. */
    @Test
    fun aSignOutIsForTheSessionItWasPressedIn() = scope.runTest {
        val session = FakeSession(sessionOf(ALICE))
        val viewModel = signedIn(session)
        session.clear()
        session.write(sessionOf(BOB))
        runCurrent()

        viewModel.signOut("session of $ALICE")
        runCurrent()

        assertEquals(SIGNED_IN, viewModel.phase)
        assertEquals(sessionOf(BOB), session.read())
    }

    @Test
    fun aSignOutThatFailsKeepsTheSessionAndIsToldOnce() = scope.runTest {
        val session = FakeSession(sessionOf(ALICE)).apply { clearFailure = IOException("busy") }
        val viewModel = signedIn(session)

        viewModel.signOut(viewModel.state.value.sessionId)
        runCurrent()
        assertEquals(SIGNED_IN, viewModel.phase)
        assertTrue(viewModel.state.value.signOutFailed)
        assertFalse(viewModel.state.value.isWorking)

        viewModel.onDismissSignOutFailure()
        runCurrent()
        assertFalse(viewModel.state.value.signOutFailed)
    }

    /** Pressed on the error screen, and by the time it fails the session has been read after all. */
    @Test
    fun whoIsInAfterAllHearsThatSigningOutHasFailed() = scope.runTest {
        val session =
            stuck(readMillis = 20_000).apply {
                clearMillis = 1_000
                clearFailure = IOException("busy")
            }
        val viewModel = start(session)
        advanceTimeBy(15_001)
        assertEquals(STORE_ERROR, viewModel.phase)

        viewModel.signOut()
        advanceTimeBy(6_001)

        assertEquals(SIGNED_IN, viewModel.phase)
        assertTrue(viewModel.state.value.signOutFailed)
    }

    @Test
    fun theNextUserDoesNotHearOfIt() = scope.runTest {
        val session = FakeSession(sessionOf(ALICE)).apply { clearFailure = IOException("busy") }
        val viewModel = signedIn(session)
        viewModel.signOut(viewModel.state.value.sessionId)
        runCurrent()
        assertTrue(viewModel.state.value.signOutFailed)

        session.invalidate()
        runCurrent()
        session.write(sessionOf(BOB))
        runCurrent()
        assertFalse(viewModel.state.value.signOutFailed)

        viewModel.signOut(viewModel.state.value.sessionId)
        runCurrent()
        assertTrue(viewModel.state.value.signOutFailed)
        session.write(sessionOf(ALICE))
        runCurrent()
        assertFalse("Straight from one to the next", viewModel.state.value.signOutFailed)
    }

    /** Tokens go to the environment they are from and to no other, so nobody may be signed in while it changes. */
    @Test
    fun theEnvironmentChangesOnceTheSessionHasEnded() = scope.runTest {
        val session = FakeSession(sessionOf(ALICE)).apply { clearMillis = 1_000 }
        val viewModel = signedIn(session)
        var signedInMeanwhile: Any? = "never changed"
        settings.beforeEnvironment = { signedInMeanwhile = session.read() }

        viewModel.changeEnvironment(STAGING, "session of $ALICE")
        advanceTimeBy(999)
        assertEquals(LOCAL, environment)
        advanceTimeBy(2)

        assertEquals(STAGING, environment)
        assertNull(signedInMeanwhile)
        assertEquals(SIGNED_OUT, viewModel.phase)
        assertEquals(STAGING, viewModel.state.value.environment)
    }

    @Test
    fun theEnvironmentStaysIfTheSessionDoes() = scope.runTest {
        val session = FakeSession(sessionOf(ALICE)).apply { clearFailure = IOException("busy") }
        val viewModel = signedIn(session)

        viewModel.changeEnvironment(STAGING, "session of $ALICE")
        runCurrent()

        assertEquals(LOCAL, environment)
        assertEquals(SIGNED_IN, viewModel.phase)
        assertTrue(viewModel.state.value.signOutFailed)
    }

    /** A store that does not answer: it is called off, and nothing happens later either. */
    @Test
    fun theEnvironmentStaysIfTheSessionTakesTooLongToEnd() = scope.runTest {
        val session = FakeSession(sessionOf(ALICE)).apply { clearMillis = 20_000 }
        val viewModel = signedIn(session)

        viewModel.changeEnvironment(STAGING, "session of $ALICE")
        advanceTimeBy(60_000)

        assertEquals(LOCAL, environment)
        assertTrue(viewModel.state.value.signOutFailed)
        assertEquals(sessionOf(ALICE), session.read())
    }

    @Test
    fun choosingTheSameEnvironmentEndsNothing() = scope.runTest {
        val viewModel = signedIn(FakeSession(sessionOf(ALICE)))

        viewModel.changeEnvironment(LOCAL, "session of $ALICE")
        runCurrent()

        assertEquals(SIGNED_IN, viewModel.phase)
    }

    /** The user leaves the app while the session is being ended. Half of a change would be worse than none. */
    @Test
    fun theEnvironmentAlsoChangesWithoutTheScreen() = scope.runTest {
        val session = FakeSession(sessionOf(ALICE)).apply { clearMillis = 1_000 }
        val access = SessionAccess(session, session, session, backgroundScope).also { it.read() }
        val screen = ViewModelStore()
        val viewModel = viewModel(access, skipSplash = true).also { screen.put("main", it) }
        runCurrent()

        viewModel.changeEnvironment(STAGING, "session of $ALICE")
        runCurrent()
        screen.clear()
        advanceTimeBy(1_001)

        assertNull(session.read())
        assertEquals(STAGING, environment)
    }

    @Test
    fun anEnvironmentThatCannotBeSavedDoesNotEndTheApp() = scope.runTest {
        val viewModel = signedIn(FakeSession(sessionOf(ALICE)))
        settings.failure = IOException("disk full")

        viewModel.changeEnvironment(STAGING, "session of $ALICE")
        runCurrent()

        assertEquals(SIGNED_OUT, viewModel.phase)
        assertEquals(LOCAL, viewModel.state.value.environment)
        assertTrue(viewModel.state.value.environmentFailed)
        assertFalse(viewModel.state.value.signOutFailed)
    }

    /** Until then a sign-in would get tokens of the environment that is on its way out. */
    @Test
    fun nobodyCanSignInBeforeTheEnvironmentHasChanged() = scope.runTest {
        val session = FakeSession(sessionOf(ALICE))
        val access = SessionAccess(session, session, session, backgroundScope).also { it.read() }
        val viewModel = viewModel(access, skipSplash = true)
        runCurrent()
        settings.beforeEnvironment = { delay(5_000) }

        viewModel.changeEnvironment(STAGING, "session of $ALICE")
        advanceTimeBy(4_999)
        assertNull("The session has ended", session.read())
        assertEquals(SIGNED_IN, viewModel.phase)
        assertTrue(viewModel.state.value.isWorking)
        val another = viewModel(access, skipSplash = true)
        advanceTimeBy(1)
        assertEquals("A screen that is opened meanwhile", SIGNED_IN, another.phase)
        assertTrue(another.state.value.isWorking)

        advanceTimeBy(5)
        assertEquals(SIGNED_OUT, viewModel.phase)
        assertEquals(STAGING, viewModel.state.value.environment)
        assertFalse(viewModel.state.value.isWorking)
    }

    @Test
    fun anEnvironmentThatIsNeverSavedDoesNotKeepTheUserWaiting() = scope.runTest {
        val session = FakeSession(sessionOf(ALICE))
        val viewModel = signedIn(session)
        settings.beforeEnvironment = { withContext(NonCancellable) { awaitCancellation() } }

        viewModel.changeEnvironment(STAGING, "session of $ALICE")
        advanceTimeBy(14_999)
        assertEquals(SIGNED_IN, viewModel.phase)
        advanceTimeBy(2)

        assertEquals(SIGNED_OUT, viewModel.phase)
        assertFalse(viewModel.state.value.isWorking)
        assertEquals(LOCAL, viewModel.state.value.environment)
        assertTrue("And is told", viewModel.state.value.environmentFailed)
        session.write(sessionOf(BOB))
        runCurrent()
        assertEquals(SIGNED_IN, viewModel.phase)
        assertFalse("Bob is not", viewModel.state.value.environmentFailed)
    }

    /** The process ends between the two steps. The next one has the old environment and nobody signed in to it. */
    @Test
    fun aChangeThatIsCutShortLeavesNoSessionBehind() = scope.runTest {
        val session = FakeSession(sessionOf(ALICE))
        val process = CoroutineScope(backgroundScope.coroutineContext + Job())
        val access = SessionAccess(session, session, session, process).also { it.read() }
        val viewModel = viewModel(access, skipSplash = true)
        runCurrent()
        settings.beforeEnvironment = { delay(5_000) }
        viewModel.changeEnvironment(STAGING, "session of $ALICE")
        advanceTimeBy(1_000)
        assertNull(session.read())

        process.cancel()
        advanceTimeBy(60_000)

        val next = start(session, skipSplash = true)
        runCurrent()
        assertEquals(SIGNED_OUT, next.phase)
        assertEquals(LOCAL, next.state.value.environment)
    }

    private fun debugMenu(buildType: String = "debug") = DebugViewModel(buildType, settings, Optional.empty())

    /** The menu of Alice is still being pressed when Bob is in. */
    @Test
    fun whatIsPressedInTheMenuIsForItsOwnSession() = scope.runTest {
        val session = FakeSession(sessionOf(ALICE))
        val viewModel = signedIn(session)
        val hers = checkNotNull(debugMenu().actions(viewModel, viewModel.state.value.sessionId))
        session.clear()
        session.write(sessionOf(BOB))
        runCurrent()

        hers.onSignOut()
        hers.onEnvironment(STAGING)
        runCurrent()
        assertEquals(sessionOf(BOB), session.read())
        assertEquals(LOCAL, environment)

        checkNotNull(debugMenu().actions(viewModel, viewModel.state.value.sessionId)).onSignOut()
        runCurrent()
        assertNull(session.read())
    }

    @Test
    fun onlyDebugAndBetaHaveAMenuAndShowTheEnvironment() = scope.runTest {
        val viewModel = signedIn(FakeSession(sessionOf(ALICE)))

        assertNotNull(debugMenu("debug").actions(viewModel, "any"))
        assertNotNull(debugMenu("beta").actions(viewModel, "any"))
        assertNull(debugMenu("release").actions(viewModel, "any"))
        val shown = listOf("debug", "beta", "release").map { debugMenu(it).environmentToShow(viewModel.state.value) }
        assertEquals(listOf(LOCAL, LOCAL, null), shown)
    }
}
