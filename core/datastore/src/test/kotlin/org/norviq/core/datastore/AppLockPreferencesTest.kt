package org.norviq.core.datastore

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import java.io.IOException
import java.time.Instant
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

private const val CODES = 100

class AppLockPreferencesTest {
    @get:Rule
    internal val fixture = StoreFileFixture("app_lock.preferences_pb")
    private val left = Instant.ofEpochSecond(1_800_000_000)

    /** As a new process makes it. */
    private fun start(): AppLockPreferences =
        DataStoreAppLockPreferences(fixture.openPreferences(APP_LOCK), fixture.log::add)

    private fun <T> AppLockPreferences.run(block: suspend AppLockPreferences.() -> T): T = fixture.run { block() }

    private fun saveEverything() = start().run {
        setBiometricLockEnabled(false)
        setBackgroundedAt(left)
        repeat(3) { addFailedCodeAttempt() }
    }

    @Test
    fun theLockIsOnAtFirstAndNothingHasHappened() = start().run {
        assertTrue(biometricLockEnabled.first())
        assertNull(backgroundedAt())
        assertEquals(0, failedCodeAttempts())
    }

    @Test
    fun everythingIsThereInTheNextProcess() {
        saveEverything()

        start().run {
            assertFalse(biometricLockEnabled.first())
            assertEquals(left, backgroundedAt())
            assertEquals(3, failedCodeAttempts())

            setBiometricLockEnabled(true)
            resetFailedCodeAttempts()
        }
        start().run {
            assertTrue(biometricLockEnabled.first())
            assertEquals(0, failedCodeAttempts())
        }
    }

    @Test
    fun eachWrongCodeIsCountedAndTheCountCanStartAgain() = start().run {
        assertEquals(listOf(1, 2, 3), List(3) { addFailedCodeAttempt() })
        assertEquals(3, failedCodeAttempts())

        resetFailedCodeAttempts()

        assertEquals(0, failedCodeAttempts())
        assertEquals(1, addFailedCodeAttempt())
    }

    @Test
    fun wrongCodesAtOnceAreAllCounted() {
        val store = start()

        val counts = fixture.run { List(CODES) { async { store.addFailedCodeAttempt() } }.awaitAll() }

        assertEquals("Each has a number of its own", (1..CODES).toList(), counts.sorted())
        start().run { assertEquals(CODES, failedCodeAttempts()) }
    }

    /** Or a cold start would give back the guesses of whoever has the phone. */
    @Test
    fun clearingForgetsWhenTheAppWasLeftAndNothingElse() {
        saveEverything()
        start().run { clear() }

        start().run {
            assertNull(backgroundedAt())
            assertFalse(biometricLockEnabled.first())
            assertEquals(3, failedCodeAttempts())
        }
    }

    /** The app was left at that time or later, never earlier. */
    @Test
    fun aTimeIsKeptToTheMillisecond() = start().run {
        setBackgroundedAt(left.plusNanos(123_999_999))

        assertEquals(left.plusMillis(123), backgroundedAt())
    }

    @Test
    fun aDamagedFileLocksAndCanBeWrittenAgain() {
        fixture.damage()
        start().run {
            assertTrue(biometricLockEnabled.first())
            assertNull(backgroundedAt())
            assertEquals(0, failedCodeAttempts())
        }
        assertEquals(listOf("app_lock damaged: androidx.datastore.core.CorruptionException"), fixture.log)

        saveEverything()
        start().run { assertEquals(3, failedCodeAttempts()) }
    }

    @Test
    fun aFileThatCannotBeReadLocksAndLosesNothing() {
        saveEverything()
        val store = start()

        fixture.whileUnreadable {
            store.run {
                assertEquals("The flow ends", listOf(true), biometricLockEnabled.toList())
                assertNull(backgroundedAt())
            }
            assertThrows("It is not 0", IOException::class.java) { store.run { failedCodeAttempts() } }
            assertThrows(IOException::class.java) { store.run { addFailedCodeAttempt() } }
        }

        assertEquals(List(2) { "app_lock not read: java.io.IOException" }, fixture.log)
        store.run {
            assertFalse(biometricLockEnabled.first())
            assertEquals(left, backgroundedAt())
            assertEquals(3, failedCodeAttempts())
        }
    }

    /** DataStore has the new value in its cache by then. */
    @Test
    fun aChangeThatIsNotSavedDoesNotTurnTheLockOff() {
        val file = FailingMove(fixture.openPreferences(APP_LOCK), fixture)
        val store = DataStoreAppLockPreferences(file, fixture.log::add)

        fixture.run {
            store.setBiometricLockEnabled(true)
            val collecting = CompletableDeferred<Unit>()
            val turnedOff =
                launch { store.biometricLockEnabled.onEach { collecting.complete(Unit) }.first { enabled -> !enabled } }
            collecting.await()

            file.failNext = true
            val failure = runCatching { store.setBiometricLockEnabled(false) }.exceptionOrNull()

            assertTrue("The change fails: $failure", failure is IOException)
            assertTrue("To a new collector", store.biometricLockEnabled.first())
            assertFalse("To an earlier one", turnedOff.isCompleted)

            store.setBiometricLockEnabled(false)
            assertFalse("Once it is saved", store.biometricLockEnabled.first())
            turnedOff.join()
        }
        assertEquals(emptyList<String>(), fixture.log)
    }
}

/**
 * Fails a change at its last step: the new file cannot take the place of the old one. Whoever comes next waits until
 * the old one is back.
 */
private class FailingMove(private val real: DataStore<Preferences>, private val fixture: StoreFileFixture) :
    DataStore<Preferences> by real {
    private val turn = Mutex()

    @Volatile var failNext = false

    override suspend fun updateData(transform: suspend (t: Preferences) -> Preferences): Preferences = turn.withLock {
        var unblock = {}
        try {
            real.updateData { old ->
                transform(old).also {
                    if (failNext) unblock = fixture.blockFile()
                    failNext = false
                }
            }
        } finally {
            unblock()
        }
    }
}
