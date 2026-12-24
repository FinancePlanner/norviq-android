package org.norviq.core.datastore

import androidx.datastore.core.DataStore
import androidx.datastore.core.handlers.ReplaceFileCorruptionHandler
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.stringPreferencesKey
import java.io.File
import java.io.IOException
import java.util.Locale
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.norviq.core.common.AppEnvironment
import org.norviq.core.common.AppLanguage
import org.norviq.core.common.Appearance

/**
 * The app's settings. The network code gets the language and the environment from here, through its
 * `LanguageProvider` and `EnvironmentProvider`.
 */
interface SettingsRepository {
    /** Has the saved values from the start. */
    val settings: StateFlow<AppSettings>

    /** Saves and publishes the choice. The app shell applies it to the screens. */
    suspend fun setLanguage(language: AppLanguage)

    suspend fun setAppearance(appearance: Appearance)

    /** Saves the choice. Only a debug build acts on it; all others stay on production. */
    suspend fun setEnvironment(environment: AppEnvironment)
}

/** What was saved gives way to the defaults if this version of the app does not know it. */
internal class DataStoreSettingsRepository(
    private val store: DataStore<Preferences>,
    private val buildType: String,
    /** Decides the language until the user chooses one. */
    private val deviceLocale: Locale
) : SettingsRepository {
    private val lock = Mutex()

    /**
     * Blocks the thread that creates the repository, usually the main thread when the app starts, for one read of
     * a file of a few hundred bytes on another thread. Without it the first API calls could go out in the wrong
     * language, or to the wrong environment. It happens once; every later answer comes from memory.
     */
    private val current = MutableStateFlow(settingsFrom(runBlocking { firstRead() }))
    override val settings: StateFlow<AppSettings> = current.asStateFlow()

    override suspend fun setLanguage(language: AppLanguage) = save(LANGUAGE, language.tag)

    override suspend fun setAppearance(appearance: Appearance) = save(APPEARANCE, appearance.name)

    override suspend fun setEnvironment(environment: AppEnvironment) = save(ENVIRONMENT, environment.name)

    private suspend fun firstRead(): Preferences = try {
        store.data.first()
    } catch (_: IOException) {
        // The app has to start without them. The file stays as it is, and the next choice reads it again.
        emptyPreferences()
    }

    /** In turn, so that the last choice saved is also the last published. */
    private suspend fun save(key: Preferences.Key<String>, value: String) = lock.withLock {
        // DataStore finishes a write whose caller has been cancelled, so it has to be published as well.
        withContext(NonCancellable) { current.value = settingsFrom(store.edit { it[key] = value }) }
    }

    private fun settingsFrom(saved: Preferences) = AppSettings(
        language = AppLanguage.entries.firstOrNull { it.tag == saved[LANGUAGE] }
            // Without the regional preferences Android 14 adds to the tag, such as pt-PT-u-mu-celsius.
            ?: AppLanguage.fromTag(deviceLocale.stripExtensions().toLanguageTag()),
        appearance = Appearance.entries.firstOrNull { it.name == saved[APPEARANCE] } ?: Appearance.SYSTEM,
        environment = AppEnvironment.resolve(buildType, saved[ENVIRONMENT].takeIf { buildType == "debug" })
    )
}

/** The file of a [SettingsRepository]. A damaged one is replaced: it holds nothing the user cannot choose again. */
internal fun settingsStore(scope: CoroutineScope, produceFile: () -> File): DataStore<Preferences> =
    PreferenceDataStoreFactory.create(
        corruptionHandler = ReplaceFileCorruptionHandler { emptyPreferences() },
        scope = scope,
        produceFile = produceFile
    )

internal val LANGUAGE = stringPreferencesKey("language")
internal val APPEARANCE = stringPreferencesKey("appearance")
internal val ENVIRONMENT = stringPreferencesKey("environment")
