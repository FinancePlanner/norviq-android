package org.norviq.app.start

import java.io.File
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.norviq.app.ALICE
import org.norviq.app.BOB
import org.norviq.app.FakeAnalytics
import org.norviq.app.FakeSession
import org.norviq.app.OneDispatcher
import org.norviq.app.sessionOf
import org.norviq.core.network.SessionTokens
import org.robolectric.RobolectricTestRunner

/** Each [launch] is a new process that finds what the one before has left. Robolectric is here for the log alone. */
@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
class SessionIdentityTest {
    @get:Rule
    val folder = TemporaryFolder()
    private val file by lazy { File(folder.root, "note") }

    private class Launch(val session: FakeSession, val analytics: FakeAnalytics)

    private suspend fun TestScope.launch(
        saved: SessionTokens?,
        cannotForget: Boolean = false,
        analyticsStarts: Boolean = true
    ): Launch {
        val dispatcher = UnconfinedTestDispatcher(testScheduler)
        val session = FakeSession(saved)
        val analytics = FakeAnalytics().also { it.cannotForget = cannotForget }
        val identity = SessionIdentity(analytics, session, session, IdentityNote(file), OneDispatcher(dispatcher))
        backgroundScope.launch(dispatcher) { identity.follow() }
        session.read()
        identity.awaitSettled()
        if (analyticsStarts) analytics.start()
        return Launch(session, analytics)
    }

    private val Launch.calls get() = analytics.calls - "start"

    @Test
    fun aRestoredSessionIsIdentifiedAtEveryLaunch() = runTest {
        repeat(3) { assertEquals(listOf("identify $ALICE"), launch(sessionOf(ALICE)).calls) }
    }

    @Test
    fun aLaunchWithoutAUserResetsNothing() = runTest {
        repeat(3) { assertEquals(emptyList<String>(), launch(null).calls) }
    }

    @Test
    fun signingInIdentifiesAndEveryEndResetsOnce() = runTest {
        val launch = launch(null)
        launch.session.write(sessionOf(ALICE))
        launch.session.clear()
        launch.session.write(sessionOf(BOB))
        launch.session.invalidate()

        assertEquals(listOf("identify $ALICE", "reset", "identify $BOB", "reset"), launch.calls)
        assertEquals(emptyList<String>(), launch(null).calls)
    }

    @Test
    fun anEndTheProcessDidNotLiveToTellIsToldAtTheNextLaunch() = runTest {
        launch(sessionOf(ALICE))

        assertEquals(listOf("reset"), launch(null).calls)
        assertEquals("Done now", emptyList<String>(), launch(null).calls)
    }

    @Test
    fun anUnforgottenUserIsResetAtEachLaunchUntilItWorks() = runTest {
        launch(sessionOf(ALICE), cannotForget = true).run {
            session.clear()
            assertEquals(listOf("identify $ALICE", "reset"), calls)
        }
        assertEquals(listOf("reset"), launch(null, cannotForget = true).calls)
        assertEquals(listOf("reset"), launch(null).calls)
        assertEquals(emptyList<String>(), launch(null).calls)
    }

    /** Then the services never ran, and nobody can have forgotten anything. */
    @Test
    fun aResetThatOnlyWaitedDoesNotCount() = runTest {
        launch(sessionOf(ALICE))
        assertEquals(listOf("reset"), launch(null, analyticsStarts = false).calls)

        assertEquals(listOf("reset"), launch(null).calls)
    }

    @Test
    fun aLateWordThatAliceIsForgottenLeavesTheNoteOfBob() = runTest {
        launch(sessionOf(ALICE))
        launch(null, analyticsStarts = false).run {
            session.write(sessionOf(BOB))
            analytics.start()
            assertEquals("identify $BOB", calls.last())
        }

        assertEquals(listOf("reset"), launch(null).calls)
    }

    /** Another process, or a state that came and went before anyone looked. */
    @Test
    fun aSessionInPlaceOfAnotherResetsFirst() = runTest {
        launch(sessionOf(ALICE))

        assertEquals(listOf("reset", "identify $BOB"), launch(sessionOf(BOB)).calls)
        assertEquals(listOf("identify $BOB"), launch(sessionOf(BOB)).calls)
    }

    @Test
    fun aSessionWithoutAUserIsNotIdentifiedButItsEndStillResets() = runTest {
        launch(sessionOf(null)).run {
            assertEquals(emptyList<String>(), calls)
            session.clear()
            assertEquals(listOf("reset"), calls)
        }
    }

    @Test
    fun nobodyIsIdentifiedWithoutANoteOfIt() = runTest {
        assertTrue(File(file, "in-the-way").mkdirs())

        assertEquals(listOf("reset"), launch(sessionOf(ALICE)).calls)
    }

    @Test
    fun theNoteHoldsNoToken() = runTest {
        launch(sessionOf(ALICE, sessionId = "random"))

        assertEquals("random", file.readText())
    }

    @Test
    fun anUnreadableNoteCountsAsOne() {
        val note = IdentityNote(file)
        assertEquals(null, note.read())
        assertTrue(File(file, "in-the-way").mkdirs())

        assertEquals("", note.read())
        assertFalse(note.write("random"))
    }
}
