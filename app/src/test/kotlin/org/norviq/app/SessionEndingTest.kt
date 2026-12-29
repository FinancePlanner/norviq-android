package org.norviq.app

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModelStore
import app.cash.turbine.test
import java.io.IOException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.norviq.app.Phase.SIGNED_IN
import org.norviq.app.Phase.SIGNED_OUT
import org.norviq.app.Phase.SPLASH
import org.norviq.app.start.AppData
import org.norviq.app.start.SessionAccess
import org.norviq.app.start.SignOut
import org.norviq.app.start.SplashTime
import org.norviq.core.common.AppEnvironment.LOCAL
import org.norviq.core.common.AppEnvironment.PRODUCTION
import org.norviq.core.common.AppEnvironment.STAGING
import org.robolectric.RobolectricTestRunner

/** What another screen knows of a session that one screen is ending. Robolectric is here for the log alone. */
@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
class SessionEndingTest {
    private val dispatcher = StandardTestDispatcher()
    private val scope = TestScope(dispatcher)
    private val settings = FakeSettings()
    private val environment get() = settings.settings.value.environment

    @Before
    fun replaceMain() = Dispatchers.setMain(dispatcher)

    @After
    fun restoreMain() = Dispatchers.resetMain()

    private fun accessTo(session: FakeSession) =
        SessionAccess(session, session, session, scope.backgroundScope).also { it.read() }

    private fun screenOn(access: SessionAccess) = MainViewModel(
        saved = SavedStateHandle(mapOf(SKIP_SPLASH to true)),
        buildType = "debug",
        session = access,
        settings = settings,
        splash = SplashTime(),
        appData = AppData { false }
    )

    /** The user goes back while the session is ending, and opens the app again. */
    @Test
    fun aScreenOpenedMeanwhileShowsThatTheSessionIsEnding() = scope.runTest {
        val session = FakeSession(sessionOf(ALICE)).apply { clearMillis = 1_000 }
        val access = accessTo(session)
        val screen = ViewModelStore()
        val first = screenOn(access).also { screen.put("first", it) }
        runCurrent()
        first.signOut("session of $ALICE")
        runCurrent()
        screen.clear()

        screenOn(access).state.test {
            assertEquals(SPLASH, awaitItem().phase)
            val second = awaitItem()
            assertEquals(SIGNED_IN, second.phase)
            assertTrue(second.isWorking)
            val after = awaitItem()
            assertEquals("Nothing in between, such as buttons that work again", SIGNED_OUT, after.phase)
            assertFalse(after.isWorking)
        }
    }

    /** Pressed as the screen is about to show it. To seem to work and then do nothing would be the worst. */
    @Test
    fun whatIsPressedOnAnotherScreenMeanwhileChangesNothing() = scope.runTest {
        val session = FakeSession(sessionOf(ALICE)).apply {
            clearMillis = 1_000
            clearFailure = IOException("busy")
        }
        val access = accessTo(session)
        val first = screenOn(access)
        val second = screenOn(access)
        runCurrent()
        first.signOut("session of $ALICE")
        second.changeEnvironment(STAGING, "session of $ALICE")
        advanceTimeBy(1_001)

        assertEquals(LOCAL, environment)
        assertTrue(first.state.value.signOutFailed)
        assertTrue("It has asked for the same, and more", second.state.value.signOutFailed)
        assertFalse(second.state.value.isWorking)
        session.clearFailure = null
        second.changeEnvironment(STAGING, "session of $ALICE")
        advanceTimeBy(1_001)
        assertEquals("And now it can", STAGING, environment)
    }

    @Test
    fun anEnvironmentChosenOnAnotherScreenMeanwhileIsSaidToHaveFailed() = scope.runTest {
        val access = accessTo(FakeSession(sessionOf(ALICE)).apply { clearMillis = 1_000 })
        val first = screenOn(access)
        val second = screenOn(access)
        runCurrent()
        first.signOut("session of $ALICE")
        second.changeEnvironment(STAGING, "session of $ALICE")
        advanceTimeBy(1_001)

        assertEquals(LOCAL, environment)
        assertEquals(SIGNED_OUT, second.state.value.phase)
        assertTrue(second.state.value.environmentFailed)
        assertFalse("It has not chosen any", first.state.value.environmentFailed)
    }

    @Test
    fun theSameEnvironmentChosenOnBothScreensFailsOnNeither() = scope.runTest {
        val access = accessTo(FakeSession(sessionOf(ALICE)).apply { clearMillis = 1_000 })
        val first = screenOn(access)
        val second = screenOn(access)
        runCurrent()
        first.changeEnvironment(STAGING, "session of $ALICE")
        second.changeEnvironment(STAGING, "session of $ALICE")
        advanceTimeBy(1_001)

        assertEquals(STAGING, environment)
        assertFalse(first.state.value.environmentFailed)
        assertFalse("It has changed to what was chosen here", second.state.value.environmentFailed)
        assertFalse(second.state.value.isWorking)
    }

    @Test
    fun theSameEnvironmentChosenOnBothScreensFailsOnBoth() = scope.runTest {
        val access = accessTo(FakeSession(sessionOf(ALICE)).apply { clearMillis = 1_000 })
        val first = screenOn(access)
        val second = screenOn(access)
        runCurrent()
        settings.failure = IOException("disk")
        first.changeEnvironment(STAGING, "session of $ALICE")
        second.changeEnvironment(STAGING, "session of $ALICE")
        advanceTimeBy(1_001)

        assertEquals(LOCAL, environment)
        assertTrue(first.state.value.environmentFailed)
        assertTrue(second.state.value.environmentFailed)
    }

    @Test
    fun anotherEnvironmentThanTheFirstScreenChoseIsSaidToHaveFailed() = scope.runTest {
        val access = accessTo(FakeSession(sessionOf(ALICE)).apply { clearMillis = 1_000 })
        val first = screenOn(access)
        val second = screenOn(access)
        runCurrent()
        first.changeEnvironment(STAGING, "session of $ALICE")
        second.changeEnvironment(PRODUCTION, "session of $ALICE")
        advanceTimeBy(1_001)

        assertEquals(STAGING, environment)
        assertFalse(first.state.value.environmentFailed)
        assertTrue(second.state.value.environmentFailed)
    }

    @Test
    fun pressingTwiceIsPressingOnce() = scope.runTest {
        val screen = screenOn(accessTo(FakeSession(sessionOf(ALICE)).apply { clearMillis = 1_000 }))
        runCurrent()
        screen.changeEnvironment(STAGING, "session of $ALICE")
        screen.changeEnvironment(STAGING, "session of $ALICE")
        advanceTimeBy(1_001)

        assertEquals(STAGING, environment)
        assertFalse(screen.state.value.environmentFailed)
        assertFalse(screen.state.value.isWorking)
    }

    @Test
    fun nobodyWaitsForeverWhenTheWorkIsCutOff() = scope.runTest {
        val session = FakeSession(sessionOf(ALICE)).apply { clearMillis = 1_000 }
        val work = CoroutineScope(coroutineContext + Job())
        val access = SessionAccess(session, session, session, work)
        val result = access.signOut()
        runCurrent()
        work.cancel()

        assertEquals(SignOut.FAILED, result.await())
        assertFalse(access.current.first().isEnding)
    }

    @Test
    fun nobodyWaitsForeverWhenTheWorkWasCutOffBefore() = scope.runTest {
        val session = FakeSession(sessionOf(ALICE))
        val work = CoroutineScope(coroutineContext + Job())
        val access = SessionAccess(session, session, session, work)
        work.cancel()
        val result = access.signOut()
        runCurrent()

        assertTrue(result.isCompleted)
        assertEquals(SignOut.FAILED, result.await())
        assertFalse(access.current.first().isEnding)
    }

    @Test
    fun nobodyWaitsForeverWhenTheWorkIsCutOffBeforeItRuns() = scope.runTest {
        val session = FakeSession(sessionOf(ALICE))
        val work = CoroutineScope(coroutineContext + Job())
        val access = SessionAccess(session, session, session, work)
        val result = access.signOut()
        work.cancel()
        runCurrent()

        assertTrue(result.isCompleted)
        assertEquals(SignOut.FAILED, result.await())
        assertFalse(access.current.first().isEnding)
    }

    /** Signing out is what both want, and it has worked. */
    @Test
    fun signingOutOnBothScreensFailsOnNeither() = scope.runTest {
        val access = accessTo(FakeSession(sessionOf(ALICE)).apply { clearMillis = 1_000 })
        val first = screenOn(access)
        val second = screenOn(access)
        runCurrent()
        first.changeEnvironment(STAGING, "session of $ALICE")
        settings.failure = IOException("disk")
        second.signOut("session of $ALICE")
        advanceTimeBy(1_001)

        assertTrue(first.state.value.environmentFailed)
        assertEquals(SIGNED_OUT, second.state.value.phase)
        assertFalse(second.state.value.environmentFailed)
        assertFalse(second.state.value.signOutFailed)
    }

    /** A limit inside the store or the settings also ends in a cancellation, though nobody has cancelled anything. */
    @Test
    fun aCancellationFromTheStoreOrTheSettingsIsAFailure() = scope.runTest {
        val session = FakeSession(sessionOf(ALICE)).apply { clearFailure = CancellationException("a limit of its own") }
        val screen = screenOn(accessTo(session))
        runCurrent()
        screen.signOut("session of $ALICE")
        runCurrent()
        assertTrue(screen.state.value.signOutFailed)
        assertFalse(screen.state.value.isWorking)

        session.clearFailure = null
        settings.beforeEnvironment = { withTimeout(10) { awaitCancellation() } }
        screen.changeEnvironment(STAGING, "session of $ALICE")
        advanceTimeBy(11)
        assertTrue(screen.state.value.environmentFailed)
        assertFalse(screen.state.value.isWorking)
        assertEquals(SIGNED_OUT, screen.state.value.phase)
    }
}
