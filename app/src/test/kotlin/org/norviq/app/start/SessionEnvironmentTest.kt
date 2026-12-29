package org.norviq.app.start

import java.io.IOException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.norviq.app.ALICE
import org.norviq.app.BOB
import org.norviq.app.FakeSession
import org.norviq.app.FakeSettings
import org.norviq.app.sessionOf
import org.norviq.core.common.AppEnvironment.LOCAL
import org.norviq.core.common.AppEnvironment.STAGING
import org.robolectric.RobolectricTestRunner

/** The sessions here are all of LOCAL. Robolectric is here for the log alone. */
@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
class SessionEnvironmentTest {
    private val settings = FakeSettings()
    private val environment get() = settings.settings.value.environment

    private fun TestScope.follow(session: FakeSession) {
        backgroundScope.launch { SessionEnvironment(session, session, settings).follow() }
        runCurrent()
    }

    /** The disk was so slow that Bob could sign in to the old environment. */
    @Test
    fun aChangeThatIsSavedTooLateIsTakenBack() = runTest {
        val session = FakeSession()
        follow(session)
        session.write(sessionOf(BOB))
        runCurrent()

        settings.setEnvironment(STAGING)
        runCurrent()

        assertEquals(LOCAL, environment)
    }

    /** Somebody was already waiting for the old server. */
    @Test
    fun aSignInThatEndsAfterTheChangeCountsToo() = runTest {
        val session = FakeSession()
        follow(session)
        settings.setEnvironment(STAGING)
        runCurrent()
        assertEquals("Nobody is in", STAGING, environment)

        session.write(sessionOf(BOB))
        runCurrent()

        assertEquals(LOCAL, environment)
    }

    @Test
    fun theNextProcessPutsItRightToo() = runTest {
        settings.setEnvironment(STAGING)
        val session = FakeSession(sessionOf(ALICE))
        follow(session)
        assertEquals("Not before the session is known", STAGING, environment)

        session.read()
        runCurrent()

        assertEquals(LOCAL, environment)
    }

    @Test
    fun aFullDiskDoesNotEndIt() = runTest {
        val session = FakeSession()
        follow(session)
        settings.setEnvironment(STAGING)
        settings.failure = IOException("disk full")
        session.write(sessionOf(ALICE))
        runCurrent()
        assertEquals(STAGING, environment)

        settings.failure = null
        session.write(sessionOf(BOB))
        runCurrent()

        assertEquals(LOCAL, environment)
    }
}
