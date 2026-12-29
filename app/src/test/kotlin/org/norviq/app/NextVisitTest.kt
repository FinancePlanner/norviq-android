package org.norviq.app

import androidx.lifecycle.SavedStateHandle
import app.cash.turbine.test
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.ExperimentalForInheritanceCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.FlowCollector
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.norviq.app.Phase.SIGNED_IN
import org.norviq.app.Phase.SIGNED_OUT
import org.norviq.app.start.AppData
import org.norviq.app.start.SessionAccess
import org.norviq.app.start.SplashTime
import org.norviq.core.datastore.SessionMonitor
import org.norviq.core.datastore.SessionState
import org.robolectric.RobolectricTestRunner

/** When the app goes on to the next visit to the signed-out screens. Robolectric is here for the log alone. */
@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
class NextVisitTest {
    private val dispatcher = StandardTestDispatcher()
    private val scope = TestScope(dispatcher)

    @Before
    fun replaceMain() = Dispatchers.setMain(dispatcher)

    @After
    fun restoreMain() = Dispatchers.resetMain()

    private fun start(session: FakeSession, monitor: SessionMonitor = session) = MainViewModel(
        saved = SavedStateHandle(mapOf(SKIP_SPLASH to true)),
        buildType = "debug",
        session = SessionAccess(session, monitor, session, scope.backgroundScope).also { it.read() },
        settings = FakeSettings(),
        splash = SplashTime(),
        appData = AppData { false }
    )

    @Test
    fun theVisitIsThatOfTheMonitor() = scope.runTest {
        fun MainViewModel.phaseAndVisit() = state.value.run { phase to visit }
        val session = FakeSession()
        val viewModel = start(session)
        assertEquals("", viewModel.state.value.visit)
        runCurrent()
        assertEquals(SIGNED_OUT to "visit 1", viewModel.phaseAndVisit())

        session.write(sessionOf(ALICE))
        runCurrent()
        assertEquals(SIGNED_IN to "visit 2", viewModel.phaseAndVisit())

        session.invalidate()
        runCurrent()
        assertEquals(SIGNED_OUT to "visit 2", viewModel.phaseAndVisit())
    }

    /** To the view model nobody was ever signed in: the state is the same as before. */
    @Test
    fun aSignInAndSignOutThatNobodySawEndTheVisit() = scope.runTest {
        val session = FakeSession()
        val viewModel = start(session)
        runCurrent()

        viewModel.state.test {
            assertEquals("visit 1", awaitItem().visit)
            session.write(sessionOf(ALICE))
            session.clear()
            val next = awaitItem()
            assertEquals(SIGNED_OUT to "visit 2", next.phase to next.visit)
        }
    }

    /** [of], but the news of a change is late. The store changes on another thread, so any of its flows can lag. */
    @OptIn(ExperimentalForInheritanceCoroutinesApi::class)
    private class Late<T>(private val of: StateFlow<T>) : StateFlow<T> by of {
        override suspend fun collect(collector: FlowCollector<T>): Nothing = of.collect {
            delay(1)
            collector.emit(it)
        }
    }

    private class Monitor(override val state: StateFlow<SessionState>, override val visit: StateFlow<String>) :
        SessionMonitor

    /** Each flow of the monitor tells of the sign-in, and what is read then is the same both times. */
    @Test
    fun oneSignInIsShownOnce() = scope.runTest {
        val session = FakeSession()
        val monitor = Monitor(session.state, Late(session.visit))
        val access = SessionAccess(session, monitor, session, backgroundScope).also { it.read() }
        advanceTimeBy(10)

        access.current.test {
            assertEquals("visit 1", awaitItem().visit)
            session.write(sessionOf(ALICE))
            assertEquals("visit 2", awaitItem().visit)
            advanceTimeBy(10)
            expectNoEvents()
        }
    }

    /** It would be an empty form to type in, for as long as it takes to hear of the session. */
    @Test
    fun aSignInDoesNotShowTheNextVisitOnItsWay() = scope.runTest {
        listOf<(FakeSession) -> SessionMonitor>(
            { it },
            { Monitor(Late(it.state), it.visit) },
            { Monitor(it.state, Late(it.visit)) }
        ).forEachIndexed { which, monitorOf ->
            val session = FakeSession()
            val viewModel = start(session, monitorOf(session))
            advanceTimeBy(10)
            val shown = mutableListOf<Pair<Phase, String>>()
            backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
                viewModel.state.collect { shown += it.phase to it.visit }
            }

            session.write(sessionOf(ALICE))
            advanceTimeBy(10)

            assertEquals("$which", SIGNED_IN to "visit 2", shown.last())
            assertFalse("$which: $shown", SIGNED_OUT to "visit 2" in shown)

            session.clear()
            session.write(sessionOf(BOB))
            session.clear()
            advanceTimeBy(10)
            assertEquals("$which", SIGNED_OUT to "visit 3", shown.last())
        }
    }
}
