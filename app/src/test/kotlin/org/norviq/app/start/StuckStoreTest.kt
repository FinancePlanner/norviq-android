package org.norviq.app.start

import java.io.File
import java.util.concurrent.CountDownLatch
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.norviq.app.ALICE
import org.norviq.app.FakeSession
import org.norviq.app.accessTo
import org.norviq.app.beforeSignOut
import org.norviq.app.sessionOf
import org.norviq.core.common.DefaultDispatcherProvider
import org.norviq.core.datastore.EncryptedTokenStore
import org.norviq.core.datastore.SessionState
import org.norviq.core.datastore.ValueCipher
import org.robolectric.RobolectricTestRunner

/** The real store, and a Keystore that blocks its thread: no time limit and no cancellation gets through to it. */
@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
class StuckStoreTest {
    @get:Rule
    val folder = TemporaryFolder()
    private val io = DefaultDispatcherProvider().io
    private val isAsked = CountDownLatch(1)
    private val answer = CountDownLatch(1)

    private inner class Keystore(private val isStuck: Boolean) : ValueCipher {
        override fun encrypt(plain: ByteArray, newKey: Boolean) = plain

        override fun decrypt(sealed: ByteArray): ByteArray {
            isAsked.countDown()
            if (isStuck) answer.await()
            return sealed
        }
    }

    private fun store(process: Job, isStuck: Boolean) = EncryptedTokenStore(
        File(folder.root, "session"),
        Keystore(isStuck),
        CoroutineScope(process + io),
        io
    )

    @Test
    fun neitherTheUserNorTheSessionIsLost() = runTest {
        val before = Job()
        store(before, isStuck = false).write(sessionOf(ALICE))
        before.cancelAndJoin()
        val process = Job()
        val store = store(process, isStuck = true)
        val events = FakeSession()
        val noSteps = beforeSignOut(backgroundScope)
        val access = SessionAccess(store, store, events, noSteps, SessionNotices(events, store), backgroundScope)

        access.read()
        runCurrent()
        withContext(io) { isAsked.await() }
        advanceTimeBy(15_001)
        assertEquals(Reading(isRunning = false, hasFailed = true), access.reading.value)

        val signOut = access.signOut()
        advanceTimeBy(15_001)
        assertTrue("It does not wait for the Keystore", signOut.isCompleted)
        assertEquals(SignOut.FAILED, signOut.await())

        answer.countDown()
        withContext(io) {
            withTimeout(10_000) { store.state.first { it != SessionState.Unknown } }
        }
        runCurrent()
        assertEquals("Not signed out after all", sessionOf(ALICE), store.read())
        process.cancelAndJoin()
    }

    /** The user has left the screen, and thinks no more of it. */
    @Test
    fun nobodyIsSignedOutLongAfterTheScreenIsGone() = runTest {
        val session = FakeSession(sessionOf(ALICE)).apply { readMillis = 70_000 }
        val access = accessTo(session, backgroundScope)
        access.read()
        advanceTimeBy(15_001)

        val screen = launch { access.signOut().await() }
        advanceTimeBy(1_000)
        screen.cancelAndJoin()
        access.read()
        advanceTimeBy(100_000)

        assertEquals(sessionOf(ALICE), session.read())
        assertEquals(SessionState.SignedIn(sessionOf(ALICE).sessionId), session.state.value)
    }

    /** What was asked for still happens when the store is free in time. */
    @Test
    fun signingOutGoesOnWithoutTheScreen() = runTest {
        val session = FakeSession(sessionOf(ALICE)).apply { readMillis = 20_000 }
        val access = accessTo(session, backgroundScope)
        access.read()
        advanceTimeBy(15_001)

        val screen = launch { access.signOut().await() }
        advanceTimeBy(1_000)
        screen.cancelAndJoin()
        advanceTimeBy(100_000)

        assertEquals(SessionState.SignedOut, session.state.value)
    }
}
