package org.norviq.core.data.security

import kotlin.time.Duration
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.norviq.core.data.security.AppLockResult.LOCKED
import org.norviq.core.data.security.AppLockResult.NOT_REQUIRED
import org.norviq.core.data.security.DeviceAuthResult.AUTHENTICATED
import org.norviq.core.data.security.DeviceAuthResult.FAILED
import org.norviq.core.data.security.DeviceAuthResult.UNAVAILABLE

/** What happens to the lock while nobody looks at the app. */
@OptIn(ExperimentalCoroutinesApi::class)
class AppLockAwayTest {
    private val phone = FakePhone()

    private fun test(body: suspend FakePhone.() -> Unit) = phone.test.runTest { phone.body() }

    /** Leaves the app, lets [end] happen [after] that, and returns an app that is open and still away. */
    private suspend fun FakePhone.openWhileAway(app: AppLockManager, after: Duration, end: suspend () -> Unit) {
        app.beAwayFor(after)
        end()
        test.runCurrent()
        assertFalse("Open, for now", app.isLocked.value)
    }

    /** The settings ask, and wait for what the user does. */
    private fun AppLockManager.askForSomethingElse(): CompletableDeferred<DeviceAuthResult> {
        val answer = CompletableDeferred<DeviceAuthResult>()
        phone.device.answer = answer::await
        phone.test.launch { authenticateDevice("title") }
        phone.test.runCurrent()
        return answer
    }

    /** An absence that begins at the end of [openWhileAway], as this process and the next one judge it. */
    private suspend fun FakePhone.assertAbsenceBegins(openedWhileAway: suspend () -> AppLockManager) {
        mapOf(9.hours to LOCKED, 30.seconds + 1.milliseconds to LOCKED, 30.seconds to NOT_REQUIRED).forEach {
            val app = openedWhileAway()
            device.answer = { FAILED }
            wait(it.key)
            assertEquals("After ${it.key}", it.value, app.comeBack())
            test.runCurrent()

            openedWhileAway()
            device.answer = { FAILED }
            wait(it.key)
            val next = start()
            next.lockAtLaunch(hasRestoredSession = true, isEnabled = true)
            assertEquals("In a new process, after ${it.key}", it.value == LOCKED, next.isLocked.value)
        }
    }

    /** The storage is slow, and the user has put the phone away by the time that the code turns out to be right. */
    @Test
    fun aRightCodeThatOpensTheAppWhileItIsAwayBeginsAnAbsence() = test {
        assertAbsenceBegins {
            startLocked().also { app -> openWhileAway(app, after = 45.seconds) { app.clear() } }
        }
    }

    /** At its end, not at the leaving: the PIN has a screen of its own, and typing it can take long. */
    @Test
    fun anUnlockThatComesWhileTheAppIsAwayBeginsAnAbsence() = test {
        assertAbsenceBegins {
            device.answer = { FAILED }
            val app = startLocked()
            val answer = CompletableDeferred<DeviceAuthResult>()
            device.answer = answer::await
            test.launch { app.unlock() }
            test.runCurrent()
            openWhileAway(app, after = 45.seconds) { answer.complete(AUTHENTICATED) }
            app
        }
    }

    /** Of an app that is open: the settings ask as well, and the PIN takes as long there. */
    @Test
    fun aProofForSomethingElseThatComesWhileTheAppIsAwayBeginsTheAbsenceAnew() = test {
        assertAbsenceBegins {
            val app = startOpen()
            val answer = CompletableDeferred<DeviceAuthResult>()
            device.answer = answer::await
            test.launch { app.authenticateDevice("title") }
            test.runCurrent()
            openWhileAway(app, after = 45.seconds) { answer.complete(AUTHENTICATED) }
            app
        }
    }

    @Test
    fun noProofBeginsNoAbsenceAnew() = test {
        listOf(FAILED, UNAVAILABLE).forEach { result ->
            val app = startOpen()
            val answer = CompletableDeferred<DeviceAuthResult>()
            device.answer = answer::await
            test.launch { app.authenticateDevice("title") }
            test.runCurrent()
            openWhileAway(app, after = 20.seconds) { answer.complete(result) }
            device.answer = { FAILED }
            wait(11.seconds)

            assertEquals("$result", LOCKED, app.comeBack())
        }
    }

    /** It is for something else than the lock. So a new process must not find a time and take the app for open. */
    @Test
    fun aProofForSomethingElseBeginsNoAbsenceBehindTheLock() = test {
        val app = startLocked()
        app.beAwayFor(5.seconds)
        device.answer = { AUTHENTICATED }

        assertEquals(AUTHENTICATED, app.authenticateDevice("title"))
        test.runCurrent()

        assertTrue(app.isLocked.value)
        assertNull(preferences.leftAt)
    }

    /** The session has ended meanwhile, so it is a proof for nobody who is here now. */
    @Test
    fun aProofForAnEarlierSessionBeginsNoAbsenceAnew() = test {
        val app = startOpen()
        val answer = app.askForSomethingElse()
        app.beAwayFor(20.seconds)
        app.onDidInvalidate()
        answer.complete(AUTHENTICATED)
        test.runCurrent()
        device.answer = { FAILED }
        wait(11.seconds)

        assertEquals(LOCKED, app.comeBack())
    }

    /** Up to Android 10 the answer of the PIN screen comes only after the return, which has locked the app by then. */
    @Test
    fun aProofOpensTheLockThatWentUpDuringTheQuestion() = test {
        val app = startOpen()
        val answer = app.askForSomethingElse()
        app.beAwayFor(34.seconds)
        assertEquals(LOCKED, app.comeBack())
        assertEquals("Not asked twice", 1, device.asked.size)

        answer.complete(AUTHENTICATED)
        test.runCurrent()

        assertFalse(app.isLocked.value)
        app.beAwayFor(30.seconds + 1.milliseconds)
        device.answer = { FAILED }
        assertEquals("And it locks again", LOCKED, app.comeBack())
    }

    @Test
    fun withoutAProofTheLockThatWentUpDuringTheQuestionStays() = test {
        listOf(FAILED, UNAVAILABLE).forEach { result ->
            val app = startOpen()
            val answer = app.askForSomethingElse()
            app.beAwayFor(34.seconds)
            app.comeBack()

            answer.complete(result)
            test.runCurrent()

            assertTrue("$result", app.isLocked.value)
        }
    }

    /** It was asked for something else, and whoever asked knew that the app was locked. */
    @Test
    fun aProofForSomethingElseDoesNotOpenALockThatWasUpBefore() = test {
        val app = startLocked()
        val answer = app.askForSomethingElse()
        app.beAwayFor(34.seconds)
        app.comeBack()

        answer.complete(AUTHENTICATED)
        test.runCurrent()

        assertTrue(app.isLocked.value)
    }

    @Test
    fun aProofForAnEarlierSessionDoesNotOpenTheLockOfTheNext() = test {
        val app = startOpen()
        val answer = app.askForSomethingElse()
        app.beAwayFor(34.seconds)
        app.onDidInvalidate()
        device.answer = { FAILED }
        assertEquals(LOCKED, app.comeBack())

        answer.complete(AUTHENTICATED)
        test.runCurrent()

        assertTrue(app.isLocked.value)
    }

    @Test
    fun aTripThatEndsWhileTheAppIsAwayBeginsAnAbsence() = test {
        val ends = listOf<suspend (CompletableDeferred<Unit>) -> Unit>(
            { it.complete(Unit) },
            { it.completeExceptionally(IllegalStateException("no answer")) },
            { it.cancel() }
        )
        ends.forEach { end ->
            assertAbsenceBegins {
                val app = startOpen()
                val trip = CompletableDeferred<Unit>()
                test.launch { runCatching { app.suppressingBackgroundLock { trip.await() } } }
                test.runCurrent()
                openWhileAway(app, after = 45.seconds) { end(trip) }
                app
            }
        }
    }

    /** One that is over does not begin it while another goes on. */
    @Test
    fun theLastTripIsTheOneThatCounts() = test {
        val app = startOpen()
        val trip = test.launch { app.suppressingBackgroundLock { awaitCancellation() } }
        test.runCurrent()
        app.appDidEnterBackground()
        app.suppressingBackgroundLock {}
        wait(45.seconds)

        assertEquals(NOT_REQUIRED, app.comeBack())
        trip.cancel()
    }

    /** Somebody puts the phone down in the browser, and somebody else comes back to the app. */
    @Test
    fun aTripIsNoExcuseForLongerThanTenMinutes() = test {
        mapOf(600.seconds to NOT_REQUIRED, 600.seconds + 1.milliseconds to LOCKED, 9.hours to LOCKED).forEach {
            val app = startOpen()
            val trip = test.launch { app.suppressingBackgroundLock { awaitCancellation() } }
            test.runCurrent()

            app.beAwayFor(it.key)

            assertEquals("${it.key}", it.value, app.comeBack())
            trip.cancel()
        }
    }

    /** The end of a trip never gives more time than there was, in the next process either. */
    @Test
    fun aTripThatEndsLateDoesNotGoBeyondTheTenMinutes() = test {
        val app = startOpen()
        val trip = test.launch { app.suppressingBackgroundLock { awaitCancellation() } }
        test.runCurrent()
        app.beAwayFor(590.seconds)
        trip.cancel()
        test.runCurrent()
        wait(11.seconds)
        val next = start()
        next.lockAtLaunch(hasRestoredSession = true, isEnabled = true)

        assertTrue(next.isLocked.value)
        assertEquals(LOCKED, app.comeBack())
    }

    /** A new process knows of no trip, however long that has lasted. */
    @Test
    fun aProcessThatEndsDuringATripStartsLocked() = test {
        listOf(10.seconds, 575.seconds).forEach {
            val app = startOpen()
            val trip = test.launch { app.suppressingBackgroundLock { awaitCancellation() } }
            test.runCurrent()
            app.beAwayFor(it)
            val next = start()

            next.lockAtLaunch(hasRestoredSession = true, isEnabled = true)

            assertTrue("$it", next.isLocked.value)
            trip.cancel()
        }
    }

    @Test
    fun aTripThatDoesNotLeaveTheAppBeginsNothing() = test {
        val app = startOpen()
        app.suppressingBackgroundLock {}
        wait(45.seconds)

        assertEquals(NOT_REQUIRED, app.comeBack())
    }

    @Test
    fun aTripFromTheLockedAppEarnsNoOtherQuestion() = test {
        val app = startLocked()

        app.suppressingBackgroundLock {
            app.beAwayFor(5.seconds)
            assertEquals(LOCKED, app.comeBack())
        }

        assertEquals(1, device.asked.size)
    }

    /** Or the time of its end would be saved, and a new process take the locked app for one that was just left. */
    @Test
    fun aTripThatEndsBehindTheLockBeginsNoAbsence() = test {
        val app = startLocked()
        val trip = test.launch { app.suppressingBackgroundLock { awaitCancellation() } }
        test.runCurrent()
        app.beAwayFor(5.seconds)
        trip.cancel()
        test.runCurrent()

        val next = start()
        next.lockAtLaunch(hasRestoredSession = true, isEnabled = true)

        assertTrue(next.isLocked.value)
    }

    /** A sign-in can end while the app is away, and it tells the lock of the end of the session before. */
    @Test
    fun aSessionThatEndsWhileTheAppIsAwayDoesNotEndTheAbsence() = test {
        val app = startOpen()
        app.beAwayFor(20.seconds)
        app.onDidInvalidate()
        wait(11.seconds)

        assertEquals(LOCKED, app.comeBack())
    }

    /** The app is back, though nobody knows yet whose it is. */
    @Test
    fun anOpeningAfterAnUndecidedReturnIsNotAway() = test {
        val app = startLocked()
        app.beAwayFor(5.seconds)
        app.appDidBecomeActive(isAuthenticated = null, isEnabled = true)

        app.clear()
        test.runCurrent()

        assertFalse(app.isLocked.value)
        assertNull(preferences.leftAt)
    }

    /** Starts the app in a new process, and says whether that is locked. */
    private suspend fun FakePhone.startsLocked(): Boolean {
        val next = start()
        next.lockAtLaunch(hasRestoredSession = true, isEnabled = true)
        return next.isLocked.value
    }

    /**
     * Whoever has the phone can end the app and start it again, and can start the phone again too. The time since then
     * comes by the time of leaving once more. No clock that they can set is asked: see `AppLockPreferencesTest`.
     */
    @Test
    fun aRestartOfThePhoneLocks() = test {
        val leaves = listOf<suspend FakePhone.() -> Unit>(
            { startOpen().appDidEnterBackground() },
            { startLocked() }
        )
        leaves.forEachIndexed { i, leave ->
            // As long after the start as the app was left after the one before, and some seconds more.
            listOf(5.seconds, 1.hours, 1.hours + 10.seconds, 1.hours + 55.seconds).forEach {
                sinceBoot = 1.hours
                leave()
                test.runCurrent()
                restart()
                wait(it)

                assertTrue("$i, $it after the start", startsLocked())
            }
        }
    }

    @Test
    fun anAppThatWasLeftOpenCannotBeOpenedLater() = test {
        startOpen().beAwayFor(45.seconds)
        test.runCurrent()

        assertTrue(startsLocked())
        test.runCurrent()
        assertNull("The start itself has found that out", preferences.leftAt)
    }

    /** One start of the phone cannot be told from another then. */
    @Test
    fun withoutABootCountAStartIsLocked() = test {
        val left = leftBefore(10.seconds)
        mapOf("then" to (null to left.bootCount), "now" to (left.bootCount to null), "ever" to (null to null)).forEach {
            preferences.leftAt = left
            bootCount = it.value.first
            sinceBoot = left.sinceBoot
            startOpen().appDidEnterBackground()
            test.runCurrent()
            bootCount = it.value.second
            wait(10.seconds)

            assertTrue("Not known ${it.key}", startsLocked())
        }
    }

    /** Nor does a time of an earlier leaving stay, which is not that of this one. */
    @Test
    fun withoutABootCountNoTimeIsSaved() = test {
        val app = startOpen()
        preferences.leftAt = leftBefore(1.seconds)
        bootCount = null

        app.appDidEnterBackground()
        test.runCurrent()

        assertNull(preferences.leftAt)
    }
}
