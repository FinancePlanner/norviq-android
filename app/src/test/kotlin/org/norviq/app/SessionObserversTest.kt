package org.norviq.app

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.delay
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
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.norviq.app.start.SessionObservers
import org.norviq.core.data.auth.SessionLifecycleObserver
import org.robolectric.RobolectricTestRunner

/** Robolectric is here for the log and the main thread. */
@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
class SessionObserversTest {
    private val dispatcher = StandardTestDispatcher()
    private val scope = TestScope(dispatcher)
    private val process = FakeProcess()
    private val session = FakeSession()
    private val told = mutableListOf<String>()

    private inner class Recorder : SessionLifecycleObserver {
        override suspend fun onSignedIn(userId: String) {
            told += "in $userId"
        }

        override suspend fun onForeground() {
            told += "front"
        }

        override suspend fun onWillInvalidate() {
            told += "soon"
        }

        override fun onDidInvalidate() {
            told += "end"
        }
    }

    private object Failing : SessionLifecycleObserver {
        override suspend fun onSignedIn(userId: String) = error("no")

        override suspend fun onForeground() = error("no")

        override suspend fun onWillInvalidate() = error("no")

        override fun onDidInvalidate() = error("no")
    }

    @Before
    fun replaceMain() = Dispatchers.setMain(dispatcher)

    @After
    fun restoreMain() = Dispatchers.resetMain()

    /** The app as it starts. The observers are told in the order they are given in. */
    private fun follow(vararg observers: SessionLifecycleObserver = arrayOf(Recorder())): SessionObservers {
        val following = SessionObservers(observers.toSet(), session, session, process, scope.backgroundScope)
        scope.backgroundScope.launch { following.follow() }
        scope.runCurrent()
        return following
    }

    private suspend fun signIn(userId: String) = session.write(sessionOf(userId))

    @Test
    fun theStartAndTheEndOfASessionAreToldOnce() = scope.runTest {
        follow()

        signIn(ALICE)
        runCurrent()
        assertEquals(listOf("in ${ALICE.uppercase()}"), told)
        told.clear()
        session.clear()
        runCurrent()

        assertEquals(listOf("end"), told)
    }

    @Test
    fun aSessionThatTheServerEndsIsOverToo() = scope.runTest {
        follow()
        signIn(ALICE)
        runCurrent()
        told.clear()

        session.invalidate()
        runCurrent()

        assertEquals(listOf("end"), told)
    }

    @Test
    fun aRestoredSessionIsToldAndNobodyBeingInIsNot() = scope.runTest {
        follow()
        session.read()
        runCurrent()
        assertEquals(emptyList<String>(), told)

        val restored = FakeSession(sessionOf(ALICE))
        val following = SessionObservers(setOf(Recorder()), restored, restored, process, backgroundScope)
        backgroundScope.launch { following.follow() }
        restored.read()
        runCurrent()

        assertEquals(listOf("in ${ALICE.uppercase()}"), told)
    }

    @Test
    fun aTokenWithoutAUserIsToldAsNoName() = scope.runTest {
        follow()

        session.write(sessionOf(null))
        runCurrent()

        assertEquals(listOf("in "), told)
    }

    /** The flow has never said that nobody was in. */
    @Test
    fun oneSessionInPlaceOfAnotherIsAnEndAndThenAStart() = scope.runTest {
        follow()
        signIn(ALICE)
        runCurrent()
        told.clear()

        session.clear()
        signIn(BOB)
        runCurrent()

        assertEquals(listOf("end", "in ${BOB.uppercase()}"), told)
    }

    /** Or it could be done for a user who has left, in the session of the next one. */
    @Test
    fun whatIsStillBeingDoneForOneSessionEndsWithIt() = scope.runTest {
        follow(
            object : SessionLifecycleObserver {
                override suspend fun onSignedIn(userId: String) {
                    delay(1_000)
                    told += "late $userId"
                }
            }
        )
        signIn(ALICE)
        advanceTimeBy(500)

        session.clear()
        signIn(BOB)
        advanceTimeBy(2_000)

        assertEquals(listOf("late ${BOB.uppercase()}"), told)
    }

    @Test
    fun comingToTheFrontIsToldWhileSomebodyIsIn() = scope.runTest {
        follow()
        process.comeToTheFront()
        runCurrent()
        assertEquals("Nobody is", emptyList<String>(), told)
        signIn(ALICE)
        runCurrent()
        told.clear()

        process.leave()
        runCurrent()
        assertEquals(emptyList<String>(), told)
        process.comeToTheFront()
        runCurrent()
        assertEquals(listOf("front"), told)

        session.clear()
        process.leave()
        process.comeToTheFront()
        runCurrent()
        assertEquals(listOf("front", "end"), told)
    }

    @Test
    fun oneThatFailsOrHangsStopsNobody() = scope.runTest {
        val stuck = object : SessionLifecycleObserver {
            override suspend fun onSignedIn(userId: String) = awaitCancellation()

            override suspend fun onWillInvalidate() = awaitCancellation()
        }
        val following = follow(Failing, stuck, Recorder())

        signIn(ALICE)
        runCurrent()
        process.comeToTheFront()
        runCurrent()
        val step = launch { following.beforeEnd(sessionOf(ALICE)) }
        runCurrent()
        step.cancel()
        session.clear()
        runCurrent()

        assertEquals(listOf("in ${ALICE.uppercase()}", "front", "soon", "end"), told)
    }

    @Test
    fun beforeASignOutEverybodyIsToldAndWaitedFor() = scope.runTest {
        val slow = object : SessionLifecycleObserver {
            override suspend fun onWillInvalidate() {
                delay(1_000)
                told += "slow"
            }
        }
        val following = follow(slow, Recorder())

        following.beforeEnd(sessionOf(ALICE))

        assertEquals(listOf("soon", "slow"), told)
    }
}
