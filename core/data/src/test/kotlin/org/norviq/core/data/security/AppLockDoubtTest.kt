package org.norviq.core.data.security

import java.io.IOException
import kotlin.time.Duration
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestCoroutineScheduler
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withContext
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.norviq.core.data.atOnce
import org.norviq.core.data.security.AppLockResult.LOCKED
import org.norviq.core.data.security.AppLockResult.NOT_REQUIRED
import org.norviq.core.data.security.AppLockResult.UNLOCKED
import org.norviq.core.data.security.DeviceAuthResult.AUTHENTICATED
import org.norviq.core.data.security.DeviceAuthResult.FAILED
import org.norviq.core.data.security.DeviceAuthResult.UNAVAILABLE
import org.norviq.core.data.security.DeviceAuthenticator.Availability

private const val LIMIT_MILLIS = 5_000L

/** As a Keystore that hangs: nobody can call it off. It ends some time, or a test that waits for it never would. */
private suspend fun hang() = withContext(NonCancellable) { delay(1.hours) }

/** What is not known counts as locked: a storage that fails or hangs, a caller who goes, a session that ends. */
@OptIn(ExperimentalCoroutinesApi::class)
class AppLockDoubtTest {
    private val phone = FakePhone()

    private fun test(body: suspend FakePhone.() -> Unit) = phone.test.runTest { phone.body() }

    /** A call that has not begun to wait has covered the app before anything else can be drawn. */
    @Test
    fun theAppIsCoveredAtOnceWhateverTheStorageDoes() = test {
        listOf(Availability.AVAILABLE, Availability.NO_CREDENTIAL).forEach {
            device.available = it
            val app = startOpen()
            preferences.during = { hang() }
            code.during = { hang() }

            app.beAwayFor(45.seconds)
            val back = test.launch(start = CoroutineStart.UNDISPATCHED) { app.appDidBecomeActive(true, true) }

            assertTrue("$it", app.isLocked.value)
            back.join()
            assertTrue("$it, and it stays", app.isLocked.value)
            // Only the code is worth waiting for, if the phone cannot be asked.
            assertEquals("$it", if (it == Availability.AVAILABLE) 0L else LIMIT_MILLIS, test.currentTime)
        }
    }

    @Test
    fun aStartEndsLockedWhenTheStorageHangs() = test {
        val hanging = listOf<FakePhone.() -> Unit>(
            { preferences.during = { hang() } },
            {
                preferences.during = {}
                code.during = { hang() }
            }
        )
        device.available = Availability.NO_CREDENTIAL
        hanging.forEach { hang ->
            hang()
            val before = test.currentTime
            val app = start()

            app.lockAtLaunch(hasRestoredSession = true, isEnabled = true)

            assertTrue(app.isLocked.value)
            assertEquals(LIMIT_MILLIS, test.currentTime - before)
        }
    }

    /** Nobody could open the app otherwise: there is nothing to ask for, and no code. */
    @Test
    fun whenTheStorageAnswersAgainTheUserGetsIn() = test {
        device.available = Availability.NO_CREDENTIAL
        listOf<suspend AppLockManager.() -> Unit>(
            { assertTrue(unlock()) },
            { assertEquals(NOT_REQUIRED, comeBack()) }
        ).forEach { tryAgain ->
            // Or the one before, which is opened while it is away, was left just now.
            preferences.leftAt = null
            code.during = { hang() }
            val app = start()
            app.lockAtLaunch(hasRestoredSession = true, isEnabled = true)
            assertFalse(app.unlock())
            app.beAwayFor(1.seconds)
            assertTrue(app.isLocked.value)
            code.during = {}

            app.tryAgain()

            assertFalse(app.isLocked.value)
        }
    }

    @Test
    fun aStorageThatFailsOpensNothing() = test {
        preferences.leftAt = leftBefore(Duration.ZERO)
        preferences.during = { throw IOException("private") }
        code.during = { throw IllegalStateException("private") }
        listOf(Availability.AVAILABLE, Availability.NO_CREDENTIAL).forEach {
            device.available = it
            val started = start()
            started.lockAtLaunch(hasRestoredSession = true, isEnabled = true)
            assertTrue("$it", started.isLocked.value)

            val app = startLocked()
            app.beAwayFor(5.seconds)
            assertEquals("$it", LOCKED, app.comeBack())
            assertFalse("$it", app.unlock())
        }
        assertTrue("$log", "Lock not looked up: java.io.IOException" in log)
        assertTrue("$log", "Lock not looked up: java.lang.IllegalStateException" in log)
        assertTrue("$log", "Time of leaving not saved: java.io.IOException" in log)
        assertTrue("$log", log.none { "private" in it })
    }

    @Test
    fun theStorageKeepsNobodyWaitingWhenTheAppIsOpenedOrLeft() = test {
        val app = startLocked()
        preferences.during = { hang() }
        device.answer = { AUTHENTICATED }

        assertTrue(app.unlock())
        app.appDidEnterBackground()
        app.comeBack()
        app.clear()

        assertEquals(0L, test.currentTime)
    }

    @Test
    fun aStartThatIsCalledOffIsLocked() = test {
        preferences.leftAt = leftBefore(Duration.ZERO)
        preferences.during = { hang() }
        val app = start()
        val call = test.launch { app.lockAtLaunch(hasRestoredSession = true, isEnabled = true) }
        test.runCurrent()

        call.cancel()
        call.join()

        assertTrue(app.isLocked.value)
    }

    /** Two screens can start at once, and neither may show anything before it is decided. */
    @Test
    fun whoeverStartsSecondWaitsForTheFirst() = test {
        val ends = listOf<FakePhone.(AppLockManagerImpl, Job) -> Unit>(
            { _, _ -> },
            { _, first -> first.cancel() },
            { app, _ -> app.onDidInvalidate() }
        )
        ends.forEachIndexed { i, end ->
            preferences.during = { hang() }
            val before = test.currentTime
            val app = start()
            val first = test.launch { app.lockAtLaunch(hasRestoredSession = true, isEnabled = true) }
            test.runCurrent()
            val second = test.launch { app.lockAtLaunch(hasRestoredSession = true, isEnabled = true) }
            test.runCurrent()
            assertFalse("$i: not decided", second.isCompleted)

            end(app, first)
            second.join()

            assertEquals("$i: only the end of the session leaves it open", i != 2, app.isLocked.value)
            assertEquals("$i", if (i == 0) LIMIT_MILLIS else 0L, test.currentTime - before)
            first.join()
            preferences.during = {}
        }
    }

    /** The thread of the first one is busy for good. */
    @Test
    fun whoeverStartsSecondDoesNotWaitForEver() = test {
        val stuck = StandardTestDispatcher(TestCoroutineScheduler())
        preferences.during = { hang() }
        val app = start()
        val first = CoroutineScope(stuck).launch(start = CoroutineStart.UNDISPATCHED) { app.lockAtLaunch(true, true) }

        app.lockAtLaunch(hasRestoredSession = true, isEnabled = true)

        assertFalse(first.isCompleted)
        assertTrue(app.isLocked.value)
        assertEquals(LIMIT_MILLIS, test.currentTime)
    }

    /** Or whoever starts the app and leaves at once would find it open. */
    @Test
    fun leavingDuringTheStartDoesNotReplaceTheTimeOfTheLastProcess() = test {
        preferences.leftAt = leftBefore(60.seconds)
        val app = start()
        app.beAwayFor(1.seconds)
        app.appDidBecomeActive(isAuthenticated = null, isEnabled = true)
        app.beAwayFor(1.seconds)
        test.runCurrent()

        app.lockAtLaunch(hasRestoredSession = true, isEnabled = true)

        assertTrue(app.isLocked.value)
    }

    /** The saved time can say that this is a return, and then the app was away again for longer. */
    @Test
    fun aLongAbsenceDuringTheStartLocks() = test {
        preferences.leftAt = leftBefore(Duration.ZERO)
        val reading = CompletableDeferred<Unit>()
        preferences.during = { if (it == "read") withContext(NonCancellable) { reading.await() } }
        val app = start()
        val start = test.launch { app.lockAtLaunch(hasRestoredSession = true, isEnabled = true) }
        test.runCurrent()
        app.beAwayFor(20.seconds)
        reading.complete(Unit)
        start.join()
        assertFalse(app.isLocked.value)
        wait(25.seconds)

        app.comeBack()

        assertTrue(app.isLocked.value)
    }

    @Test
    fun aQuestionThatBreaksOffOpensNothingAndCanBeAskedAgain() = test {
        val app = startLocked()
        listOf(IllegalStateException("private"), CancellationException("private")).forEach { failure ->
            device.answer = { throw failure }
            assertFalse(app.unlock())
            assertEquals(UNAVAILABLE, app.authenticateDevice("title"))
            assertTrue(app.isLocked.value)
        }
        assertTrue("$log", log.isNotEmpty() && log.none { "private" in it })
        device.availabilityFailure = IllegalStateException("private")
        app.beAwayFor(1.seconds)
        assertEquals("It may be possible to ask", LOCKED, app.comeBack())

        device.answer = { AUTHENTICATED }
        assertTrue(app.unlock())
    }

    /** Not even if the answer comes all the same: nobody is there to act on it. */
    @Test
    fun aCallerWhoGoesOpensNothing() = test {
        val app = startLocked()
        val answer = CompletableDeferred<DeviceAuthResult>()
        device.answer = { withContext(NonCancellable) { answer.await() } }
        val call = test.launch { app.unlock() }
        test.runCurrent()

        call.cancel()
        answer.complete(AUTHENTICATED)
        call.join()

        assertTrue(app.isLocked.value)
        assertTrue("The next one can ask", app.unlock())
    }

    @Test
    fun thereIsOneQuestionAtATime() = test {
        val app = startLocked()
        val answer = CompletableDeferred<DeviceAuthResult>()
        device.answer = answer::await
        app.beAwayFor(5.seconds)
        val first = test.async { app.comeBack() }
        test.runCurrent()

        assertFalse(app.unlock())
        assertEquals(FAILED, app.authenticateDevice("title"))
        assertEquals(LOCKED, app.comeBack())
        assertEquals(2, device.asked.size)
        answer.complete(AUTHENTICATED)

        assertEquals(UNLOCKED, first.await())
    }

    @Test
    fun onAnyThreadsThereIsOneQuestion() {
        // Virtual time has one thread. This is about the steps of the state, which wait for nothing.
        repeat(50) { _ ->
            val storage = phone.storage(phone.limiter(), TestScope())
            val state = LockState(storage) { 1.seconds }
            state.beginLaunch()
            state.endLaunch(isOpen = false)

            val locks = atOnce(List(4) { { state.lockToOpen(isAutomatic = true) } }).filterNotNull()

            assertEquals(1, locks.size)
            assertEquals(1, atOnce(List(4) { { state.open(locks.single()) } }).count { it })
        }
    }

    /** The server can end the session at any time, and then the sign-in is on the screen. */
    @Test
    fun aSessionThatEndsWhileTheUserIsAskedLeavesTheAppOpen() = test {
        DeviceAuthResult.entries.forEach { result ->
            device.answer = { FAILED }
            val app = startLocked()
            device.answer = {
                app.onDidInvalidate()
                result
            }

            assertFalse("$result", app.unlock())

            assertFalse("$result", app.isLocked.value)
        }
    }

    /** The question is still on the screen when the next user has come and gone. */
    @Test
    fun anAnswerFromOneSessionOpensNothingOfTheNext() = test {
        val attempts = limiter()
        val app = startLocked(attempts)
        val late = CompletableDeferred<DeviceAuthResult>()
        device.answer = late::await
        val first = test.async { app.unlock() }
        test.runCurrent()
        app.onDidInvalidate()

        device.answer = { FAILED }
        app.beAwayFor(45.seconds)
        assertEquals("The old question is not in the way", LOCKED, app.comeBack())
        assertEquals(3, device.asked.size)
        repeat(3) { attempts.recordFailure() }
        late.complete(AUTHENTICATED)

        assertFalse(first.await())
        assertTrue(app.isLocked.value)
        test.runCurrent()
        assertEquals(3, preferences.wrongCodes)
    }

    /** That there is no code can be the work of the end itself. */
    @Test
    fun noCodeInOneSessionOpensNothingOfTheNext() = test {
        device.available = Availability.NO_CREDENTIAL
        val app = startOpen()
        val reading = CompletableDeferred<Unit>()
        code.during = { reading.await() }
        app.beAwayFor(45.seconds)
        val first = test.launch { app.comeBack() }
        test.runCurrent()
        app.onDidInvalidate()
        device.available = Availability.AVAILABLE
        app.beAwayFor(45.seconds)
        app.comeBack()

        device.available = Availability.NO_CREDENTIAL
        reading.complete(Unit)
        first.join()

        assertTrue(app.isLocked.value)
    }

    @Test
    fun aSessionThatEndsDuringTheStartIsNotLockedAfterwards() = test {
        preferences.during = { if (it == "read") hang() }
        val app = start()
        val start = test.launch { app.lockAtLaunch(hasRestoredSession = true, isEnabled = true) }
        test.runCurrent()

        app.onDidInvalidate()
        start.join()

        assertFalse(app.isLocked.value)
    }

    /** The end only asks. What it asks for has its place before all that comes later. */
    @Test
    fun theEndOfOneSessionTakesNothingFromTheNext() = test {
        val attempts = limiter()
        val app = startLocked(attempts)
        repeat(9) { attempts.recordFailure() }
        val saving = CompletableDeferred<Unit>()
        test.runCurrent()
        preferences.changes.clear()
        // Only what belongs to the end is slow, so whatever does not wait for its turn comes first.
        preferences.during = { if (it == "forget" || it == "reset") saving.await() }

        app.onDidInvalidate()
        app.appDidEnterBackground()
        val next = List(2) { test.async(start = CoroutineStart.UNDISPATCHED) { attempts.recordFailure() } }
        assertEquals(emptyList<String>(), preferences.changes)
        saving.complete(Unit)

        assertEquals("The count of the one before is gone", listOf(9, 8), next.awaitAll())
        test.runCurrent()
        assertEquals(listOf("forget", "left"), preferences.changes.filter { it == "forget" || it == "left" })
        assertEquals(listOf("reset", "wrong", "wrong"), preferences.changes - listOf("forget", "left"))
        assertEquals(leftBefore(Duration.ZERO), preferences.leftAt)
    }

    @Test
    fun aCountThatCouldNotBeResetDoesNotReachTheNextSession() = test {
        val attempts = limiter()
        val app = startLocked(attempts)
        repeat(9) { attempts.recordFailure() }
        preferences.during = { throw IOException("disk full") }
        app.onDidInvalidate()
        test.runCurrent()
        preferences.during = {}

        assertEquals(9, attempts.recordFailure())
        assertTrue("$log", "Wrong codes not reset: java.io.IOException" in log)
    }
}
