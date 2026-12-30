package org.norviq.core.data.auth

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.norviq.core.datastore.SessionMonitor
import org.norviq.core.datastore.SessionState
import org.norviq.core.datastore.SessionState.SignedIn
import org.norviq.core.datastore.SessionState.SignedOut

/** The app's word that a session is over comes when it comes. Here it is `onDidInvalidate`, called by the test. */
@OptIn(ExperimentalCoroutinesApi::class)
class DataObserversTest {
    private class Monitor : SessionMonitor {
        override val state = MutableStateFlow<SessionState>(SessionState.Unknown)
        override val visit: StateFlow<String> = MutableStateFlow("visit")
    }

    private class Observer : SessionLifecycleObserver {
        val told = mutableListOf<String>()
        var failure: Exception? = null
        val ends get() = told.count { it == "end" }

        private fun tell(what: String) {
            told += what
            failure?.let { throw it }
        }

        override suspend fun onSignedIn(userId: String) = tell("in $userId")

        override suspend fun onForeground() = tell("front")

        override suspend fun onWillInvalidate() = tell("soon")

        override fun onDidInvalidate() = tell("end")
    }

    private val monitor = Monitor()
    private val first = Observer()
    private val second = Observer()
    private val log = mutableListOf<String>()
    private val observers = DataObservers(monitor, setOf(first, second), log::add)

    private fun start(sessionId: String) {
        observers.beforeStart()
        monitor.state.value = SignedIn(sessionId)
        observers.afterStart(sessionId)
    }

    /** It was there when the app started, and nobody here has seen it begin. */
    @Test
    fun theEndOfARestoredSessionIsTold() {
        monitor.state.value = SignedIn("a")
        monitor.state.value = SignedOut

        observers.onDidInvalidate()

        assertEquals(1, first.ends)
        assertEquals(1, second.ends)
    }

    @Test
    fun aSignInTellsOfTheEndBeforeAnythingElse() {
        monitor.state.value = SignedIn("a")

        observers.beforeStart()

        assertEquals(1, first.ends)
        assertEquals(1, second.ends)
    }

    @Test
    fun aWordThatComesAfterTheNextSignInTakesNothingFromIt() {
        monitor.state.value = SignedIn("a")
        monitor.state.value = SignedOut
        start("b")

        observers.onDidInvalidate()

        assertEquals("Only the one of the sign-in", 1, first.ends)
    }

    @Test
    fun aWordThatComesInTheMiddleOfASignInTakesNothingFromIt() {
        observers.beforeStart()
        observers.onDidInvalidate()
        monitor.state.value = SignedIn("b")
        observers.onDidInvalidate()
        observers.afterStart("b")

        assertEquals(1, first.ends)
    }

    @Test
    fun theEndOfTheNewSessionIsToldAgain() {
        start("b")
        monitor.state.value = SignedOut

        observers.onDidInvalidate()

        assertEquals(2, first.ends)
    }

    /** The server can refuse it at once, and the word of that comes before the sign-in is over. */
    @Test
    fun anEndInTheMiddleOfItsOwnSignInIsNotLost() {
        observers.beforeStart()
        monitor.state.value = SignedIn("b")
        monitor.state.value = SignedOut
        observers.onDidInvalidate()
        assertEquals("Not yet", 1, first.ends)

        observers.afterStart("b")

        assertEquals(2, first.ends)
    }

    /** Whoever was in is still in, and leaves later. */
    @Test
    fun afterASignInThatFailedTheEndOfTheSessionBeforeIsTold() {
        start("a")
        observers.beforeStart()
        observers.afterStart(null)
        observers.onDidInvalidate()
        assertEquals("One for each sign-in", 2, first.ends)

        monitor.state.value = SignedOut
        observers.onDidInvalidate()

        assertEquals(3, first.ends)
    }

    @Test
    fun oneThatFailsStopsNobody() = runTest {
        first.failure = IllegalStateException("private")

        observers.onSignedIn("A")
        observers.onForeground()
        observers.onWillInvalidate()
        observers.onDidInvalidate()
        first.failure = CancellationException("a limit of its own")
        observers.onForeground()

        assertEquals(listOf("in A", "front", "soon", "end", "front"), second.told)
        assertEquals(5, log.size)
        assertTrue("$log", log.none { "private" in it || "A" in it })
    }

    @Test
    fun oneThatHangsHoldsUpNobodyAndCanBeCalledOff() = runTest {
        val stuck = object : SessionLifecycleObserver {
            override suspend fun onWillInvalidate() = awaitCancellation()
        }
        val both = DataObservers(monitor, linkedSetOf(stuck, first), log::add)

        val call = launch { both.onWillInvalidate() }
        runCurrent()
        assertEquals(listOf("soon"), first.told)
        call.cancel()
        runCurrent()

        assertTrue(call.isCompleted)
        assertEquals(emptyList<String>(), log)
    }
}
