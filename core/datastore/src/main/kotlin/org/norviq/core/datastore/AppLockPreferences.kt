package org.norviq.core.datastore

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import java.io.IOException
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map

/** The name of the file, and what a log calls it. */
internal const val APP_LOCK = "app_lock"

/**
 * When the app was left, as the phone counts it: [sinceBoot] is the time since its start, which goes on while it
 * sleeps, and [bootCount] is how often it had been started by then. Unlike the clock, no app and no setting of the
 * phone can change either.
 */
data class TimeOfLeaving(val bootCount: Int, val sinceBoot: Duration)

/**
 * What the app lock has to know in the next process too.
 *
 * What is not known is on the locked side. If the file is damaged, or cannot be read this time, the lock is on and
 * nobody knows when the app was left, which locks it when it starts. A damaged file starts again empty, and with it the
 * count of wrong codes at 0; the other one stays as it is. Every change throws an [IOException] if it could not be
 * saved.
 */
interface AppLockPreferences {
    /**
     * Whether the user wants the lock; true until they say otherwise. After a file that cannot be read this time the
     * flow ends with true, and whoever collects it again makes it read again.
     */
    val biometricLockEnabled: Flow<Boolean>

    suspend fun setBiometricLockEnabled(enabled: Boolean)

    /** When the app was left, to the millisecond. Null if it is in use, or nobody knows. */
    suspend fun backgroundedAt(): TimeOfLeaving?

    /** Both parts of [time] in one step, and [clear] forgets both in one. */
    suspend fun setBackgroundedAt(time: TimeOfLeaving)

    /**
     * How many wrong security codes there have been since the count was last set to 0.
     *
     * @throws IOException if the file cannot be read this time. It is not 0 then: that would give every guess back.
     */
    suspend fun failedCodeAttempts(): Int

    /**
     * Counts one more wrong code, and returns how many there are now. Two at once count as two. To be called before the
     * user is told that the code was wrong, or ending the app would win a guess.
     *
     * @throws IOException if the file cannot be read or written this time. The code is not counted then.
     */
    suspend fun addFailedCodeAttempt(): Int

    /** For the attempt limiter: after a right code, a device unlock, and at the end of a session. */
    suspend fun resetFailedCodeAttempts()

    /** Forgets when the app was left. The user's choice stays, and so does the count: see [resetFailedCodeAttempts]. */
    suspend fun clear()
}

internal class DataStoreAppLockPreferences(
    private val store: DataStore<Preferences>,
    private val log: (String) -> Unit
) : AppLockPreferences {
    /** `data` only says when to look. What it has may not have been saved: see [saved]. */
    override val biometricLockEnabled: Flow<Boolean> = store.data
        .map { store.saved() }
        .catch {
            if (it !is IOException) throw it
            log("$APP_LOCK not read: ${it.javaClass.name}")
            emit(emptyPreferences())
        }.map { it[ENABLED] ?: true }
        .distinctUntilChanged()

    override suspend fun setBiometricLockEnabled(enabled: Boolean) {
        store.edit { it[ENABLED] = enabled }
    }

    override suspend fun backgroundedAt(): TimeOfLeaving? {
        val saved = store.savedOrNothing(APP_LOCK, log)
        val bootCount = saved[LEFT_BOOT_COUNT]
        val sinceBoot = saved[LEFT_SINCE_BOOT]
        // One without the other says nothing.
        return if (bootCount == null || sinceBoot == null) null else TimeOfLeaving(bootCount, sinceBoot.milliseconds)
    }

    override suspend fun setBackgroundedAt(time: TimeOfLeaving) {
        store.edit {
            it[LEFT_BOOT_COUNT] = time.bootCount
            it[LEFT_SINCE_BOOT] = time.sinceBoot.inWholeMilliseconds
        }
    }

    override suspend fun failedCodeAttempts(): Int = store.saved().failedAttempts

    override suspend fun addFailedCodeAttempt(): Int =
        store.edit { it[FAILED_ATTEMPTS] = it.failedAttempts + 1 }.failedAttempts

    override suspend fun resetFailedCodeAttempts() {
        store.edit { it -= FAILED_ATTEMPTS }
    }

    override suspend fun clear() {
        store.edit {
            it -= LEFT_BOOT_COUNT
            it -= LEFT_SINCE_BOOT
        }
    }
}

private val ENABLED = booleanPreferencesKey("use_biometric_lock")
private val LEFT_BOOT_COUNT = intPreferencesKey("app_lock_left_boot_count")
private val LEFT_SINCE_BOOT = longPreferencesKey("app_lock_left_since_boot_millis")
private val FAILED_ATTEMPTS = intPreferencesKey("app_lock_failed_code_attempts")

private val Preferences.failedAttempts: Int get() = this[FAILED_ATTEMPTS] ?: 0
