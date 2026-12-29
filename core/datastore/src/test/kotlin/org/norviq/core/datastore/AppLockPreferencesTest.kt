package org.norviq.core.datastore

import java.io.IOException
import java.time.Instant
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.toList
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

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
        setFailedCodeAttempts(3)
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
            setFailedCodeAttempts(0)
        }
        start().run {
            assertTrue(biometricLockEnabled.first())
            assertEquals(0, failedCodeAttempts())
        }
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
            assertThrows(IOException::class.java) { store.run { setFailedCodeAttempts(4) } }
        }

        assertEquals(List(2) { "app_lock not read: java.io.IOException" }, fixture.log)
        store.run {
            assertFalse(biometricLockEnabled.first())
            assertEquals(left, backgroundedAt())
            assertEquals(3, failedCodeAttempts())
        }
    }
}
