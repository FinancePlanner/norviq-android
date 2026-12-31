package org.norviq.core.data.security

import kotlin.time.Duration
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.norviq.core.data.security.AppLockResult.LOCKED
import org.norviq.core.data.security.AppLockResult.NOT_REQUIRED
import org.norviq.core.data.security.AppLockResult.UNLOCKED
import org.norviq.core.data.security.DeviceAuthResult.AUTHENTICATED
import org.norviq.core.data.security.DeviceAuthResult.FAILED
import org.norviq.core.data.security.DeviceAuthResult.UNAVAILABLE
import org.norviq.core.data.security.DeviceAuthenticator.Availability
import org.norviq.core.data.security.SecurityCodeAttemptLimiter.Companion.MAX_ATTEMPTS

/** When the app locks, when it asks, and what opens it. `AppLockManagerTests.swift` on iOS. */
@OptIn(ExperimentalCoroutinesApi::class)
class AppLockManagerImplTest {
    private val phone = FakePhone()

    private fun test(body: suspend FakePhone.() -> Unit) = phone.test.runTest { phone.body() }

    @Test
    fun aShortAbsenceDoesNotLock() = test {
        listOf(10.seconds, 30.seconds).forEach {
            val app = startOpen()

            app.beAwayFor(it)

            assertEquals("$it", NOT_REQUIRED, app.comeBack())
            assertFalse("$it", app.isLocked.value)
        }
        assertEquals(emptyList<String>(), device.asked)
    }

    @Test
    fun aLongAbsenceLocksBeforeTheUserIsAsked() = test {
        val app = startOpen()
        val answer = CompletableDeferred<DeviceAuthResult>()
        device.answer = answer::await
        app.beAwayFor(30.seconds + 1.milliseconds)

        app.appDidBecomeActive(isAuthenticated = true, isEnabled = true)
        assertTrue(app.isLocked.value)
        assertEquals(emptyList<String>(), device.asked)

        val result = test.async { app.enforceIfNeeded(isAuthenticated = true, isEnabled = true) }
        test.runCurrent()
        assertEquals(listOf("Unlock Norviq"), device.asked)
        assertTrue("Until there is an answer", app.isLocked.value)
        answer.complete(AUTHENTICATED)

        assertEquals(UNLOCKED, result.await())
        assertFalse(app.isLocked.value)
        assertEquals("Not again when the question closes", NOT_REQUIRED, app.comeBack())
        assertEquals(1, device.asked.size)
    }

    /** The language can change while the app runs. */
    @Test
    fun theTitleOfTheQuestionIsAskedForEachTime() = test {
        promptTitle = "Unlock, the first time"
        val app = startLocked()

        promptTitle = "Unlock, the second time"
        app.unlock()

        assertEquals(listOf("Unlock, the first time", "Unlock, the second time"), device.asked)
    }

    /** Or 30 seconds could be collected in pieces. */
    @Test
    fun aShortAbsenceDoesNotCountLater() = test {
        val app = startOpen()
        app.beAwayFor(10.seconds)
        app.comeBack()
        wait(1.minutes)

        assertEquals(NOT_REQUIRED, app.comeBack())
        test.runCurrent()
        assertNull(preferences.leftAt)
    }

    @Test
    fun aLockedAppStaysLockedHoweverShortTheNextAbsenceIs() = test {
        val app = startOpen()
        app.beAwayFor(45.seconds)
        assertEquals(LOCKED, app.comeBack())

        app.beAwayFor(5.seconds)

        assertEquals(LOCKED, app.comeBack())
        assertTrue(app.isLocked.value)
        assertEquals("One question for each return", 2, device.asked.size)
        test.runCurrent()
        assertNull("Nobody knows when, and that locks", preferences.leftAt)

        val next = start()
        next.lockAtLaunch(hasRestoredSession = true, isEnabled = true)
        assertTrue("In a new process too", next.isLocked.value)
    }

    @Test
    fun afterACancelItIsUpToTheUser() = test {
        val app = startLocked()
        assertEquals(1, device.asked.size)

        repeat(3) { assertEquals(LOCKED, app.comeBack()) }
        assertEquals(1, device.asked.size)

        assertFalse(app.unlock())
        assertEquals("The button is no return either", LOCKED, app.comeBack())
        assertEquals(2, device.asked.size)

        device.answer = { AUTHENTICATED }
        assertTrue(app.unlock())
        assertFalse(app.isLocked.value)
    }

    /** The phone asks for a PIN on a screen of its own, which sends the app to the background. */
    @Test
    fun theQuestionItselfEarnsNoOtherOne() = test {
        val app = startLocked()
        val answer = CompletableDeferred<DeviceAuthResult>()
        device.answer = answer::await
        app.beAwayFor(5.seconds)
        val first = test.async { app.comeBack() }
        test.runCurrent()

        app.beAwayFor(5.seconds)
        assertEquals(LOCKED, app.comeBack())
        answer.complete(FAILED)

        assertEquals(LOCKED, first.await())
        assertEquals(LOCKED, app.comeBack())
        assertEquals(2, device.asked.size)
    }

    @Test
    fun aStartIsLockedUnlessTheAppWasLeftJustNow() = test {
        // How long ago, or null if nobody knows. One that is still to come is not of this start of the phone.
        val absences = mapOf(
            null to true,
            Duration.ZERO to false,
            10.seconds to false,
            30.seconds to false,
            30.seconds + 1.milliseconds to true,
            45.seconds to true,
            (-1).milliseconds to true
        )
        absences.forEach { (ago, isLocked) ->
            preferences.leftAt = ago?.let(::leftBefore)
            val app = start()

            app.lockAtLaunch(hasRestoredSession = true, isEnabled = true)

            assertEquals("Left $ago ago", isLocked, app.isLocked.value)
        }
        assertEquals(emptyList<String>(), device.asked)
    }

    @Test
    fun aStartWithoutASessionOrTheSettingIsOpen() = test {
        listOf(false to true, true to false).forEach { (hasSession, isEnabled) ->
            val app = start()

            app.lockAtLaunch(hasSession, isEnabled)

            assertFalse("$hasSession, $isEnabled", app.isLocked.value)
        }
    }

    @Test
    fun aLockedStartAsksOnce() = test {
        val app = start()
        app.lockAtLaunch(hasRestoredSession = true, isEnabled = true)

        repeat(2) { assertEquals(LOCKED, app.enforceIfNeeded(isAuthenticated = true, isEnabled = true)) }

        assertEquals(1, device.asked.size)
    }

    /** Another language starts the screens again, and they restore the session. */
    @Test
    fun aProcessStartsOnce() = test {
        device.answer = { AUTHENTICATED }
        val app = start()
        app.lockAtLaunch(hasRestoredSession = true, isEnabled = true)
        assertTrue(app.unlock())
        val signedInLater = startOpen()

        listOf(app, signedInLater).forEach {
            it.lockAtLaunch(hasRestoredSession = true, isEnabled = true)
            assertFalse(it.isLocked.value)
        }
    }

    @Test
    fun whatNothingCouldOpenIsNotLocked() = test {
        listOf(Availability.NO_CREDENTIAL, Availability.HARD_ERROR).forEach {
            device.available = it
            val app = startOpen()
            app.beAwayFor(45.seconds)

            assertEquals("$it", NOT_REQUIRED, app.comeBack())
            assertFalse("$it", app.isLocked.value)
            val next = start()
            preferences.leftAt = null
            next.lockAtLaunch(hasRestoredSession = true, isEnabled = true)
            assertFalse("$it", next.isLocked.value)
        }
        assertEquals(emptyList<String>(), device.asked)
    }

    @Test
    fun aSecurityCodeIsEnoughToLock() = test {
        code.hasCode = true
        listOf(Availability.NO_CREDENTIAL, Availability.HARD_ERROR).forEach {
            device.available = it
            val app = startOpen()
            app.beAwayFor(45.seconds)

            assertEquals("$it", LOCKED, app.comeBack())
            assertFalse("$it", app.unlock())
            assertTrue("$it", app.isLocked.value)
            val next = start()
            next.lockAtLaunch(hasRestoredSession = true, isEnabled = true)
            assertTrue("$it", next.isLocked.value)
        }
        assertEquals(emptyList<String>(), device.asked)
    }

    /** iOS signs the user out. */
    @Test
    fun aQuestionThatCannotBeShownLeavesTheLock() = test {
        val app = startLocked()
        device.answer = { UNAVAILABLE }
        app.beAwayFor(5.seconds)

        assertEquals(LOCKED, app.comeBack())
        assertFalse(app.unlock())

        assertTrue(app.isLocked.value)
    }

    @Test
    fun aSessionThatNobodyKnowsYetDecidesNothing() = test {
        val app = startOpen()
        app.beAwayFor(45.seconds)

        app.appDidBecomeActive(isAuthenticated = null, isEnabled = true)
        assertFalse(app.isLocked.value)
        assertEquals(NOT_REQUIRED, app.enforceIfNeeded(isAuthenticated = null, isEnabled = true))
        app.appDidBecomeActive(isAuthenticated = true, isEnabled = true)
        assertTrue("It was an absence all the same", app.isLocked.value)

        app.appDidBecomeActive(isAuthenticated = null, isEnabled = true)
        assertTrue(app.isLocked.value)
        assertEquals(emptyList<String>(), device.asked)
    }

    @Test
    fun withoutASessionOrTheSettingTheAppIsOpen() = test {
        listOf(false to true, true to false).forEach { (isAuthenticated, isEnabled) ->
            val app = startLocked()

            app.appDidBecomeActive(isAuthenticated, isEnabled)

            assertFalse("$isAuthenticated, $isEnabled", app.isLocked.value)
            assertEquals(NOT_REQUIRED, app.enforceIfNeeded(isAuthenticated, isEnabled))
            test.runCurrent()
            assertNull(preferences.leftAt)
            assertEquals("Nor is it locked for the next one", NOT_REQUIRED, app.comeBack())
        }
    }

    @Test
    fun askingForSomethingElseLeavesTheLockAsItIs() = test {
        val title = "Turn on app lock for Norviq"
        device.answer = { AUTHENTICATED }
        val open = startOpen()
        assertEquals(AUTHENTICATED, open.authenticateDevice(title))
        assertFalse(open.isLocked.value)
        device.answer = { FAILED }
        val locked = startLocked()

        device.answer = { AUTHENTICATED }
        assertEquals(AUTHENTICATED, locked.authenticateDevice(title))

        assertTrue(locked.isLocked.value)
        assertEquals(listOf(title, "Unlock Norviq", title), device.asked)
        device.available = Availability.NO_CREDENTIAL
        assertEquals(UNAVAILABLE, open.authenticateDevice(title))
        assertEquals("Not asked", 3, device.asked.size)
    }

    @Test
    fun aTripThatTheAppItselfBeginsIsNoAbsence() = test {
        val app = startOpen()

        app.suppressingBackgroundLock {
            // One that is over does not end the other.
            app.suppressingBackgroundLock {}
            app.beAwayFor(45.seconds)
        }
        assertEquals(NOT_REQUIRED, app.comeBack())
        runCatching { app.suppressingBackgroundLock { error("no browser") } }

        app.beAwayFor(45.seconds)
        assertEquals("The next one is", LOCKED, app.comeBack())
    }

    @Test
    fun whateverOpensTheAppStartsTheCountAgain() = test {
        listOf<suspend AppLockManager.() -> Unit>(
            { assertTrue(unlock()) },
            { clear() },
            { (this as AppLockManagerImpl).onDidInvalidate() }
        ).forEach { open ->
            val attempts = limiter()
            device.answer = { FAILED }
            val app = startLocked(attempts)
            repeat(4) { attempts.recordFailure() }
            device.answer = { AUTHENTICATED }

            app.open()

            assertFalse(app.isLocked.value)
            assertEquals(MAX_ATTEMPTS - 1, attempts.recordFailure())
            assertNull(preferences.leftAt)
        }
    }

    @Test
    fun aCancelTakesNoWrongCodeBack() = test {
        val attempts = limiter()
        val app = startLocked(attempts)
        repeat(4) { attempts.recordFailure() }

        assertFalse(app.unlock())

        assertEquals(MAX_ATTEMPTS - 5, attempts.recordFailure())
    }
}
