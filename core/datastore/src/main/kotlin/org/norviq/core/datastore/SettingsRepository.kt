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
import kotlinx.coroutines.flow.update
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

    /**
     * Saves and publishes the choice. From Android 13 it is saved by Android, which then starts the screens again.
     * Before that the app shell has to.
     */
    suspend fun setLanguage(language: AppLanguage)

    /**
     * Publishes the language again if it was changed outside the app: in Android's settings for the app, or for the
     * phone while the user has chosen none here. Answers at once. The app shell calls it before it builds a screen.
     */
    fun refreshLanguage()

    suspend fun setAppearance(appearance: Appearance)

    /** Saves the choice. [AppEnvironment.resolve] decides whether this build may use it. */
    suspend fun setEnvironment(environment: AppEnvironment)
}

/** What was saved gives way to the defaults if this version of the app does not know it. */
internal class DataStoreSettingsRepository(
    private val store: DataStore<Preferences>,
    private val buildType: String,
    /** The phone's language counts until the user chooses one. */
    private val languages: SystemLanguages,
    /** Gets the class of an error, never its message. */
    private val log: (String) -> Unit
) : SettingsRepository {
    private val lock = Mutex()

    /** What is in the file. */
    @Volatile private var saved = emptyPreferences()

    /**
     * Blocks the thread that creates the repository, usually the main thread when the app starts, for one read of
     * a file of a few hundred bytes on another thread. Without it the first API calls could go out in the wrong
     * language, or to the wrong environment. It happens once; every later answer comes from memory.
     */
    private val current = MutableStateFlow(settingsFrom(runBlocking { firstRead() }.also { saved = it }))
    override val settings: StateFlow<AppSettings> = current.asStateFlow()

    /** From Android 13 its own setting for the app is the only one, so that there are no two to disagree. */
    override suspend fun setLanguage(language: AppLanguage) = if (languages.keepsAChoice) {
        languages.choice = Locale.forLanguageTag(language.tag)
        refreshLanguage()
    } else {
        save(LANGUAGE, language.tag)
    }

    override fun refreshLanguage() = current.update { it.copy(language = languageFrom(saved)) }

    override suspend fun setAppearance(appearance: Appearance) = save(APPEARANCE, appearance.name)

    override suspend fun setEnvironment(environment: AppEnvironment) = save(ENVIRONMENT, environment.name)

    private suspend fun firstRead(): Preferences = try {
        store.data.first().let { if (languages.keepsAChoice && LANGUAGE in it) handOver(it) else it }
    } catch (e: IOException) {
        // The app has to start without them. The file stays as it is, and the next choice reads it again.
        log("Settings not read: ${e.javaClass.name}")
        emptyPreferences()
    }

    /**
     * The language was chosen before the phone got Android 13. It moves there, once. If it cannot be deleted here, that
     * is left to the next choice or the next launch.
     */
    private suspend fun handOver(before: Preferences): Preferences {
        val chosen = AppLanguage.entries.firstOrNull { it.tag == before[LANGUAGE] }
        if (chosen != null && languages.choice == null) languages.choice = Locale.forLanguageTag(chosen.tag)
        return try {
            store.edit { it -= LANGUAGE }
        } catch (e: IOException) {
            log("Language not handed over: ${e.javaClass.name}")
            before.toMutablePreferences().apply { this -= LANGUAGE }
        }
    }

    /** In turn, so that the last choice saved is also the last published. */
    private suspend fun save(key: Preferences.Key<String>, value: String) = lock.withLock {
        // DataStore finishes a write whose caller has been cancelled, so it has to be published as well.
        withContext(NonCancellable) {
            saved =
                store.edit {
                    it[key] = value
                    // One that could not be handed over would come back over Android's.
                    if (languages.keepsAChoice) it -= LANGUAGE
                }
            current.value = settingsFrom(saved)
        }
    }

    private fun settingsFrom(saved: Preferences) = AppSettings(
        language = languageFrom(saved),
        appearance = Appearance.entries.firstOrNull { it.name == saved[APPEARANCE] } ?: Appearance.SYSTEM,
        environment = AppEnvironment.resolve(buildType, saved[ENVIRONMENT])
    )

    private fun languageFrom(saved: Preferences) = AppLanguage.entries.firstOrNull { it.tag == saved[LANGUAGE] }
        // Without the regional preferences Android 14 adds to the tag, such as pt-PT-u-mu-celsius.
        ?: AppLanguage.fromTag((languages.choice ?: languages.phone).stripExtensions().toLanguageTag())
}

/** The file of a [SettingsRepository]. A damaged one is replaced: it holds nothing the user cannot choose again. */
internal fun settingsStore(
    scope: CoroutineScope,
    log: (String) -> Unit,
    produceFile: () -> File
): DataStore<Preferences> = PreferenceDataStoreFactory.create(
    corruptionHandler =
        ReplaceFileCorruptionHandler {
            log("Settings damaged: ${it.javaClass.name}")
            emptyPreferences()
        },
    scope = scope,
    produceFile = produceFile
)

internal val LANGUAGE = stringPreferencesKey("language")
internal val APPEARANCE = stringPreferencesKey("appearance")
internal val ENVIRONMENT = stringPreferencesKey("environment")
