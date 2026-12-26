package org.norviq.app

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModelStore
import app.cash.turbine.test
import java.io.IOException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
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
import org.junit.Test
import org.junit.runner.RunWith
import org.norviq.app.Phase.SIGNED_IN
import org.norviq.app.Phase.SIGNED_OUT
import org.norviq.app.Phase.SPLASH
import org.norviq.app.start.AppData
import org.norviq.app.start.SessionAccess
import org.norviq.app.start.SplashTime
import org.norviq.core.common.AppEnvironment.LOCAL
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
        assertFalse("It has asked for nothing", second.state.value.signOutFailed)
        assertFalse(second.state.value.isWorking)
        session.clearFailure = null
        second.changeEnvironment(STAGING, "session of $ALICE")
        advanceTimeBy(1_001)
        assertEquals("And now it can", STAGING, environment)
    }
}
