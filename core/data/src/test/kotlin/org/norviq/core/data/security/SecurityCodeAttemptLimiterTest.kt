package org.norviq.core.data.security

import java.io.IOException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.norviq.core.data.security.SecurityCodeAttemptLimiter.Companion.MAX_ATTEMPTS

@OptIn(ExperimentalCoroutinesApi::class)
class SecurityCodeAttemptLimiterTest {
    private val preferences = FakeAppLockPreferences()
    private val limiter = SecurityCodeAttemptLimiterImpl(preferences)

    private suspend fun isIoFailure(call: suspend SecurityCodeAttemptLimiter.() -> Unit) =
        runCatching { limiter.call() }.exceptionOrNull() is IOException

    @Test
    fun theTenthWrongCodeIsTheLast() = runTest {
        assertEquals(10, MAX_ATTEMPTS)

        assertEquals((MAX_ATTEMPTS - 1 downTo 0).toList(), List(MAX_ATTEMPTS) { limiter.recordFailure() })
    }

    /** Somebody has ended the app before it could sign the user out. Each new process would give one more guess. */
    @Test
    fun afterTheTenthEveryAttemptIsOneTooMany() = runTest {
        repeat(MAX_ATTEMPTS) { limiter.recordFailure() }

        repeat(3) {
            val left = SecurityCodeAttemptLimiterImpl(preferences).recordFailure()
            assertTrue("$left", left < 0)
        }
        // More than anybody types, and still no new guesses.
        preferences.wrongCodes = Int.MAX_VALUE - 1
        repeat(3) { assertTrue("${preferences.wrongCodes}", limiter.recordFailure() < 0) }
        preferences.wrongCodes = -100
        assertTrue("Far beyond that", limiter.recordFailure() < 0)

        limiter.reset()
        assertEquals(MAX_ATTEMPTS - 1, limiter.recordFailure())
    }

    @Test
    fun theCountGoesOnInTheNextProcess() = runTest {
        repeat(4) { limiter.recordFailure() }

        assertEquals(MAX_ATTEMPTS - 5, SecurityCodeAttemptLimiterImpl(preferences).recordFailure())
    }

    @Test
    fun afterAResetTheCountStartsAgain() = runTest {
        repeat(4) { limiter.recordFailure() }

        limiter.reset()

        assertEquals(MAX_ATTEMPTS - 1, limiter.recordFailure())
    }

    @Test
    fun twoAtOnceCountAsTwo() = runTest {
        val saving = CompletableDeferred<Unit>()
        preferences.during = { saving.await() }
        val both = List(2) { async { limiter.recordFailure() } }
        runCurrent()

        saving.complete(Unit)

        assertEquals(listOf(MAX_ATTEMPTS - 1, MAX_ATTEMPTS - 2), both.awaitAll())
        assertEquals(2, preferences.wrongCodes)
    }

    @Test
    fun whatCannotBeSavedIsNotCountedAndIsNoNumber() = runTest {
        limiter.recordFailure()
        preferences.during = { throw IOException("disk full") }

        assertTrue(isIoFailure { recordFailure() })

        preferences.during = {}
        assertEquals(MAX_ATTEMPTS - 2, limiter.recordFailure())
    }

    /** Or the count of whoever was in before would go on for the next one. */
    @Test
    fun aResetThatCouldNotBeSavedIsMadeUpFor() = runTest {
        repeat(9) { limiter.recordFailure() }
        preferences.during = { throw IOException("disk full") }
        assertTrue(isIoFailure { reset() })
        assertTrue("Nor is anything counted before that", isIoFailure { recordFailure() })
        preferences.during = {}

        assertEquals(MAX_ATTEMPTS - 1, limiter.recordFailure())
        assertEquals("Once is enough", MAX_ATTEMPTS - 2, limiter.recordFailure())
    }

    @Test
    fun aResetTakesNothingThatIsCountedAfterIt() = runTest {
        val saving = CompletableDeferred<Unit>()
        preferences.during = { saving.await() }
        launch { limiter.recordFailure() }
        runCurrent()

        launch(start = CoroutineStart.UNDISPATCHED) { limiter.reset() }
        val next = async(start = CoroutineStart.UNDISPATCHED) { limiter.recordFailure() }
        saving.complete(Unit)

        assertEquals(MAX_ATTEMPTS - 1, next.await())
        assertEquals(listOf("wrong", "reset", "wrong"), preferences.changes)
        assertEquals(1, preferences.wrongCodes)
    }
}
