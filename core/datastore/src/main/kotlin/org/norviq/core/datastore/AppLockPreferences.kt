package org.norviq.core.datastore

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import java.io.IOException
import java.time.Instant
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map

/** The name of the file, and what a log calls it. */
internal const val APP_LOCK = "app_lock"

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
    suspend fun backgroundedAt(): Instant?

    suspend fun setBackgroundedAt(time: Instant)

    /**
     * How many wrong security codes there have been since the count was last set to 0.
     *
     * @throws IOException if the file cannot be read this time. It is not 0 then: that would give every guess back.
     */
    suspend fun failedCodeAttempts(): Int

    /** To be called before the user is told that a code was wrong, or ending the app would win a guess. */
    suspend fun setFailedCodeAttempts(count: Int)

    /** Forgets when the app was left. The user's choice stays, and so does the count, which only a right code ends. */
    suspend fun clear()
}

internal class DataStoreAppLockPreferences(
    private val store: DataStore<Preferences>,
    private val log: (String) -> Unit
) : AppLockPreferences {
    override val biometricLockEnabled: Flow<Boolean> = store.data
        .catch {
            if (it !is IOException) throw it
            log("$APP_LOCK not read: ${it.javaClass.name}")
            emit(emptyPreferences())
        }.map { it[ENABLED] ?: true }
        .distinctUntilChanged()

    override suspend fun setBiometricLockEnabled(enabled: Boolean) {
        store.edit { it[ENABLED] = enabled }
    }

    override suspend fun backgroundedAt(): Instant? =
        store.savedOrNothing(APP_LOCK, log)[BACKGROUNDED_AT]?.let(Instant::ofEpochMilli)

    override suspend fun setBackgroundedAt(time: Instant) {
        store.edit { it[BACKGROUNDED_AT] = time.toEpochMilli() }
    }

    override suspend fun failedCodeAttempts(): Int = store.saved()[FAILED_ATTEMPTS] ?: 0

    override suspend fun setFailedCodeAttempts(count: Int) {
        store.edit { it[FAILED_ATTEMPTS] = count }
    }

    override suspend fun clear() {
        store.edit { it -= BACKGROUNDED_AT }
    }
}

private val ENABLED = booleanPreferencesKey("use_biometric_lock")
private val BACKGROUNDED_AT = longPreferencesKey("app_lock_backgrounded_at")
private val FAILED_ATTEMPTS = intPreferencesKey("app_lock_failed_code_attempts")
