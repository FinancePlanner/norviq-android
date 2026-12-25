package org.norviq.app

import androidx.lifecycle.SavedStateHandle
import app.cash.turbine.test
import java.io.IOException
import java.security.ProviderException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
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
                true
            }
        )

    private val MainViewModel.phase get() = state.value.phase

    @Test
    fun withoutASessionTheSplashEndsAfterTwoSeconds() = scope.runTest {
        start(FakeSession()).state.test {
            assertEquals(MainUiState(SPLASH, Appearance.SYSTEM, AppLanguage.ENGLISH), awaitItem())
            advanceTimeBy(1_999)
            expectNoEvents()
            advanceTimeBy(2)
            assertEquals(MainUiState(SIGNED_OUT, Appearance.SYSTEM, AppLanguage.ENGLISH), awaitItem())
        }
    }

    @Test
    fun withASessionTheUserIsSignedInAfterTheSplash() = scope.runTest {
        val session = FakeSession(sessionOf(ALICE))
        start(session).state.test {
            assertEquals(SPLASH, awaitItem().phase)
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

    @Test
    fun theSettingsAreFollowed() = scope.runTest {
        val viewModel = start(FakeSession(), skipSplash = true)
        settings.setAppearance(Appearance.DARK)
        settings.setLanguage(AppLanguage.PORTUGUESE_PT)
        runCurrent()

        assertEquals(MainUiState(SIGNED_OUT, Appearance.DARK, AppLanguage.PORTUGUESE_PT), viewModel.state.value)
    }
}
