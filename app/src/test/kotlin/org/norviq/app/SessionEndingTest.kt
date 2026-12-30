package org.norviq.app

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModelStore
import app.cash.turbine.test
import dagger.Lazy
import java.io.IOException
import java.security.ProviderException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.norviq.app.Phase.SIGNED_IN
import org.norviq.app.Phase.SIGNED_OUT
import org.norviq.app.Phase.SPLASH
import org.norviq.app.start.AppData
import org.norviq.app.start.AppSignOut
import org.norviq.app.start.BEFORE_END_MILLIS
import org.norviq.app.start.BeforeSignOut
import org.norviq.app.start.SessionAccess
import org.norviq.app.start.SessionNotices
import org.norviq.app.start.SignOut
import org.norviq.app.start.SplashTime
import org.norviq.core.common.AppEnvironment.LOCAL
import org.norviq.core.common.AppEnvironment.PRODUCTION
import org.norviq.core.common.AppEnvironment.STAGING
import org.norviq.core.data.auth.SessionEndStep
import org.norviq.core.data.auth.SignOutUseCase.Source
import org.norviq.core.network.SessionTokens
import org.robolectric.RobolectricTestRunner

/** What another screen knows of a session that one screen is ending. Robolectric is here for the log alone. */
@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
class SessionEndingTest {
    private val dispatcher = StandardTestDispatcher()
    private val scope = TestScope(dispatcher)
    private val settings = FakeSettings()
    private val environment get() = settings.settings.value.environment
    private val analytics = FakeAnalytics()

    /** Of sessions that the server has ended, which none is here. */
    private var announcements = 0

    @Before
    fun replaceMain() = Dispatchers.setMain(dispatcher)

    @After
    fun restoreMain() = Dispatchers.resetMain()

    @After
    fun nothingWasAnnounced() = assertEquals(0, announcements)

    private fun accessTo(
        session: FakeSession,
        vararg steps: SessionEndStep,
        notices: SessionNotices = SessionNotices(session, session)
    ): SessionAccess {
        scope.backgroundScope.launch(UnconfinedTestDispatcher(scope.testScheduler)) {
            session.invalidated.collect { announcements++ }
        }
        val before = beforeSignOut(scope.backgroundScope, steps.toSet(), analytics)
        return accessTo(session, scope.backgroundScope, before = before, notices = notices).also { it.read() }
    }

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
        val access = accessTo(session, work)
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
        val access = accessTo(session, work)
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
        val access = accessTo(session, work)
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

    @Test
    fun theStepsRunWithTheTokensWhileTheSessionIsStillThere() = scope.runTest {
        val session = FakeSession(sessionOf(ALICE))
        val given = mutableListOf<SessionTokens>()
        val answer = CompletableDeferred<Unit>()
        val access = accessTo(
            session,
            {
                given += it
                answer.await()
            }
        )
        runCurrent()

        val result = access.signOut()
        runCurrent()
        assertEquals(listOf(sessionOf(ALICE)), given)
        assertEquals("Not before the step is over", sessionOf(ALICE), session.read())
        answer.complete(Unit)
        runCurrent()

        assertNull(session.read())
        assertEquals(SignOut.DONE, result.await())
    }

    /** One that waits for an answer, and one that cannot even be called off. */
    @Test
    fun stepsThatNeverReturnShareOneLimit() = scope.runTest {
        val session = FakeSession(sessionOf(ALICE))
        val access = accessTo(
            session,
            { awaitCancellation() },
            { withContext(NonCancellable) { awaitCancellation() } }
        )
        runCurrent()

        val result = access.signOut()
        advanceTimeBy(BEFORE_END_MILLIS)
        assertEquals(sessionOf(ALICE), session.read())
        advanceTimeBy(1)

        assertNull(session.read())
        assertTrue(result.isCompleted)
        assertEquals(SignOut.DONE, result.await())
    }

    @Test
    fun aStepThatIsTooLateIsCalledOff() = scope.runTest {
        var isOver = false
        val access = accessTo(
            FakeSession(sessionOf(ALICE)),
            {
                delay(BEFORE_END_MILLIS + 1)
                isOver = true
            }
        )
        runCurrent()

        access.signOut()
        advanceTimeBy(2 * BEFORE_END_MILLIS)

        assertFalse(isOver)
    }

    @Test
    fun aStepThatFailsStopsNeitherTheOthersNorTheSignOut() = scope.runTest {
        val session = FakeSession(sessionOf(ALICE))
        var hasRun = false
        val access = accessTo(
            session,
            { error("no") },
            { throw CancellationException("a limit of its own") },
            { hasRun = true }
        )
        runCurrent()

        assertEquals(SignOut.DONE, access.signOut().await())
        assertTrue(hasRun)
        assertNull(session.read())
    }

    @Test
    fun analyticsThatCannotBeMadeStopNeitherTheStepsNorTheSignOut() = scope.runTest {
        val session = FakeSession(sessionOf(ALICE))
        var hasRun = false
        val steps = setOf(SessionEndStep { hasRun = true })
        val before = BeforeSignOut(Lazy { steps }, Lazy { error("no") }, backgroundScope)
        val access = accessTo(session, backgroundScope, before = before).also { it.read() }
        runCurrent()

        assertEquals(SignOut.DONE, access.signOut(source = Source.SETTINGS).await())

        assertTrue(hasRun)
        assertNull(session.read())
    }

    @Test
    fun stepsThatCannotBeMadeDoNotStopTheSignOut() = scope.runTest {
        val session = FakeSession(sessionOf(ALICE))
        val before = BeforeSignOut(Lazy { error("no") }, Lazy { analytics }, backgroundScope)
        val access = accessTo(session, backgroundScope, before = before).also { it.read() }
        runCurrent()

        assertEquals(SignOut.DONE, access.signOut(source = Source.SETTINGS).await())

        assertEquals(listOf("track user_logged_out"), analytics.calls)
        assertNull(session.read())
    }

    /** The Keystore may hang when it is asked again, and signing out is the way out of just that. */
    @Test
    fun withoutAKnownSessionThereAreNoSteps() = scope.runTest {
        var runs = 0
        val nobody = FakeSession()
        val unreadable = FakeSession(sessionOf(ALICE)).apply { readFailure = ProviderException("busy") }
        listOf(nobody, unreadable).forEach { session ->
            val access = accessTo(session, { runs++ })
            runCurrent()

            assertEquals(SignOut.DONE, access.signOut().await())
            assertEquals("Read at the start and not again", 1, session.reads)
        }
        assertEquals(0, runs)
    }

    @Test
    fun twoSignOutsAtOnceAreOne() = scope.runTest {
        var runs = 0
        val access = accessTo(FakeSession(sessionOf(ALICE)), { runs++ })
        runCurrent()

        val both = List(2) { access.signOut(source = Source.SETTINGS) }

        assertEquals(List(2) { SignOut.DONE }, both.map { it.await() })
        assertEquals(1, runs)
        assertEquals(listOf("track user_logged_out"), analytics.calls)
    }

    @Test
    fun whatFollowsComesAfterTheStepsAndTheEnd() = scope.runTest {
        val session = FakeSession(sessionOf(ALICE))
        val order = mutableListOf<String>()
        val access = accessTo(session, { order += "step ${session.read() != null}" })
        runCurrent()

        access.signOut(follow = { order += "follow ${session.read() != null}" }).await()

        assertEquals(listOf("step true", "follow false"), order)
    }

    @Test
    fun whoeverAskedForItCanGo() = scope.runTest {
        val session = FakeSession(sessionOf(ALICE))
        val answer = CompletableDeferred<Unit>()
        val access = accessTo(session, { answer.await() })
        runCurrent()
        val screen = launch { AppSignOut(access)(Source.IMPORT_MENU) }
        runCurrent()

        screen.cancel()
        runCurrent()
        answer.complete(Unit)
        runCurrent()

        assertNull(session.read())
    }

    @Test
    fun theUserReadsWhyTheyHaveToSignInAgain() = scope.runTest {
        val session = FakeSession(sessionOf(ALICE))
        val notices = SessionNotices(session, session)
        val screen = screenOn(accessTo(session, notices = notices))
        runCurrent()
        assertNull(screen.state.value.notice)

        notices.show(SessionNotice.SESSION_EXPIRED)
        runCurrent()
        assertEquals(SessionNotice.SESSION_EXPIRED, screen.state.value.notice)
        screen.dismissNotice()
        runCurrent()
        assertNull(screen.state.value.notice)
    }

    @Test
    fun whatAskedForASignOutIsPassedOnForTheSessionItWasShownIn() = scope.runTest {
        val screen = screenOn(accessTo(FakeSession(sessionOf(ALICE))))
        runCurrent()

        screen.signOut("session of $BOB", Source.LOCK_OVERLAY)
        runCurrent()
        assertEquals(emptyList<String>(), analytics.calls)
        assertEquals(SIGNED_IN, screen.state.value.phase)

        screen.signOut("session of $ALICE", Source.LOCK_OVERLAY)
        runCurrent()
        assertEquals(listOf("track user_logged_out"), analytics.calls)
        assertEquals(SIGNED_OUT, screen.state.value.phase)
    }

    /** While it can still be told whose it was. */
    @Test
    fun aSignOutThatTheUserChoseIsCountedBeforeTheSteps() = scope.runTest {
        (Source.entries + null).forEach { source ->
            analytics.calls.clear()
            val access = accessTo(FakeSession(sessionOf(ALICE)), { analytics.calls += "step" })
            runCurrent()

            access.signOut(source = source).await()

            val isChosen = source != null && source != Source.TOO_MANY_CODES
            val expected = if (isChosen) listOf("track user_logged_out", "step") else listOf("step")
            assertEquals("$source", expected, analytics.calls)
        }
    }

    @Test
    fun onlyTooManyWrongCodesAreExplainedAndOnlyToWhoIsOut() = scope.runTest {
        Source.entries.forEach { source ->
            val session = FakeSession(sessionOf(ALICE)).apply { clearFailure = IOException("busy") }
            val notices = SessionNotices(session, session)
            val signOut = AppSignOut(accessTo(session, notices = notices))
            runCurrent()

            assertFalse("$source", signOut(source))
            assertNull("$source", notices.notice.value)
            session.clearFailure = null
            assertTrue("$source", signOut(source))

            val expected = SessionNotice.TOO_MANY_CODE_ATTEMPTS.takeIf { source == Source.TOO_MANY_CODES }
            assertEquals("$source", expected, notices.notice.value)
        }
    }
}
