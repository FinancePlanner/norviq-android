package org.norviq.app

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.norviq.app.SessionNotice.SESSION_EXPIRED
import org.norviq.app.SessionNotice.TOO_MANY_CODE_ATTEMPTS
import org.norviq.app.start.SessionNotices
import org.norviq.core.data.auth.SessionEndStep
import org.norviq.core.data.auth.SignOutUseCase.Source

@OptIn(ExperimentalCoroutinesApi::class)
class SessionNoticesTest {
    private val session = FakeSession(sessionOf(ALICE))
    private val notices = SessionNotices(session, session)

    @Test
    fun aSessionThatTheServerEndsIsExplainedUntilTheUserHasReadIt() = runTest {
        backgroundScope.launch { notices.follow() }
        runCurrent()
        assertNull(notices.notice.value)

        repeat(2) {
            session.invalidate()
            runCurrent()
            assertEquals("Each time", SESSION_EXPIRED, notices.notice.value)
            notices.dismiss()
            assertNull(notices.notice.value)
        }
    }

    @Test
    fun aSignOutThatTheUserChoseIsNotExplainedAndALaterEndIs() = runTest {
        backgroundScope.launch { notices.follow() }
        val access = accessTo(session, backgroundScope, notices = notices).also { it.read() }
        runCurrent()

        access.signOut().await()
        runCurrent()
        assertNull(notices.notice.value)
        session.write(sessionOf(BOB))
        runCurrent()
        session.invalidate()
        runCurrent()

        assertEquals(SESSION_EXPIRED, notices.notice.value)
    }

    /** The server has just been told that the sign-in is over, and so refuses whoever still wants a new token. */
    @Test
    fun aRefusalDuringASignOutThatTheUserChoseIsNotWhyTheyAreOut() = runTest {
        (Source.entries + null).forEach { source ->
            val session = FakeSession(sessionOf(ALICE))
            val notices = SessionNotices(session, session)
            backgroundScope.launch { notices.follow() }
            val refused = SessionEndStep {
                session.invalidate()
                delay(1_000)
            }
            val before = beforeSignOut(backgroundScope, setOf(refused))
            val access = accessTo(session, backgroundScope, before = before, notices = notices).also { it.read() }
            runCurrent()

            val result = access.signOut(source = source)
            advanceTimeBy(500)
            assertEquals("$source", SESSION_EXPIRED, notices.notice.value)
            result.await()
            runCurrent()

            val expected = TOO_MANY_CODE_ATTEMPTS.takeIf { source == Source.TOO_MANY_CODES }
            assertEquals("$source", expected, notices.notice.value)
        }
    }

    /** A dialog that is still open belongs to the session before, whoever has signed in now. */
    @Test
    fun aNoticeThatNobodyHasReadEndsWithTheNextSignIn() = runTest {
        backgroundScope.launch { notices.follow() }
        val access = accessTo(session, backgroundScope, notices = notices).also { it.read() }
        runCurrent()
        session.invalidate()
        runCurrent()
        assertEquals(SESSION_EXPIRED, notices.notice.value)

        session.write(sessionOf(BOB))
        runCurrent()
        assertNull(notices.notice.value)
        access.signOut(source = Source.SETTINGS).await()
        runCurrent()

        assertNull(notices.notice.value)
    }
}
