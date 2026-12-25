package org.norviq.core.datastore

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import java.io.File
import java.io.IOException
import java.util.Locale
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.norviq.core.common.AppEnvironment
import org.norviq.core.common.AppEnvironment.LOCAL
import org.norviq.core.common.AppEnvironment.PRODUCTION
import org.norviq.core.common.AppEnvironment.STAGING
import org.norviq.core.common.AppLanguage.ENGLISH
import org.norviq.core.common.AppLanguage.PORTUGUESE_PT
import org.norviq.core.common.Appearance
import org.norviq.core.common.DefaultDispatcherProvider

class SettingsRepositoryTest {
    @get:Rule
    val folder = TemporaryFolder()
    private val dispatchers = DefaultDispatcherProvider()
    private var process = Job()
    private lateinit var file: File

    /** Runs when DataStore is about to write a change, which it then does whether or not the caller is still there. */
    @Volatile private var onWrite: () -> Unit = {}

    /** Runs once a change is in the file, and the repository does not know that yet. */
    @Volatile private var onWritten: () -> Unit = {}

    @Before
    fun chooseFile() {
        file = File(folder.root, "settings.preferences_pb")
    }

    @After
    fun stop() = runBlocking { process.cancelAndJoin() }

    /** The repository as a new process makes it. */
    private fun start(buildType: String = "debug", locale: String = "en-US"): SettingsRepository {
        stop()
        process = Job()
        val real = settingsStore(CoroutineScope(process + dispatchers.io)) { file }
        val hooked =
            object : DataStore<Preferences> by real {
                override suspend fun updateData(transform: suspend (t: Preferences) -> Preferences) =
                    real.updateData { transform(it).also { onWrite() } }.also { onWritten() }
            }
        return DataStoreSettingsRepository(hooked, buildType, Locale.forLanguageTag(locale))
    }

    private fun <T> run(block: suspend CoroutineScope.() -> T): T =
        runBlocking(dispatchers.default) { withTimeout(2 * WAIT_SECONDS * 1_000, block) }

    private val SettingsRepository.languageNow get() = DataStoreModule.languageProvider(this).current()
    private val SettingsRepository.environmentNow get() = DataStoreModule.environmentProvider(this).current()

    @Test
    fun defaultsFollowTheDeviceAndTheBuild() {
        listOf("debug", "beta", "release").forEach { buildType ->
            val expected = AppSettings(ENGLISH, Appearance.SYSTEM, AppEnvironment.resolve(buildType, null))
            assertEquals(expected, start(buildType).settings.value)
        }
        val languages =
            mapOf(
                "en-US" to ENGLISH,
                "pt-PT" to PORTUGUESE_PT,
                "pt-BR" to ENGLISH,
                "fr-FR" to ENGLISH,
                // The user's regional preferences, which Android 14 and later add to the locale.
                "pt-PT-u-mu-celsius" to PORTUGUESE_PT
            )
        languages.forEach { (locale, language) -> assertEquals(locale, language, start(locale = locale).languageNow) }
    }

    @Test
    fun savedChoicesAreThereFromTheFirstCall() {
        val repository = start()
        run {
            repository.setLanguage(PORTUGUESE_PT)
            repository.setAppearance(Appearance.DARK)
            repository.setEnvironment(STAGING)
        }
        val chosen = AppSettings(PORTUGUESE_PT, Appearance.DARK, STAGING)
        assertEquals(chosen, repository.settings.value)

        assertEquals(PORTUGUESE_PT, start().languageNow)
        assertEquals(STAGING, start().environmentNow)
        assertEquals(chosen, start().settings.value)
    }

    @Test
    fun chosenLanguageWinsOverTheDevice() {
        val repository = start(locale = "pt-PT")
        run { repository.setLanguage(ENGLISH) }

        assertEquals(ENGLISH, repository.languageNow)
        assertEquals(ENGLISH, start(locale = "pt-PT").languageNow)
    }

    @Test
    fun environmentFollowsTheChoiceAsFarAsTheBuildAllows() {
        // What each build uses once LOCAL, STAGING or PRODUCTION is saved.
        val allowed =
            mapOf(
                "debug" to listOf(LOCAL, STAGING, PRODUCTION),
                "beta" to listOf(PRODUCTION, STAGING, PRODUCTION),
                "release" to listOf(PRODUCTION, PRODUCTION, PRODUCTION)
            )
        allowed.forEach { (buildType, expected) ->
            listOf(LOCAL, STAGING, PRODUCTION).zip(expected).forEach { (chosen, used) ->
                val repository = start(buildType)
                run { repository.setEnvironment(chosen) }

                assertEquals("$buildType, $chosen", used, repository.environmentNow)
                assertEquals("$buildType, $chosen, after a restart", used, start(buildType).environmentNow)
            }
        }
    }

    @Test
    fun savedValuesTheAppNoLongerKnowsGiveTheDefaults() {
        run {
            settingsStore(CoroutineScope(process + dispatchers.io)) { file }.updateData {
                it.toMutablePreferences().apply {
                    this[LANGUAGE] = "de"
                    this[APPEARANCE] = "SEPIA"
                    this[ENVIRONMENT] = "MOON"
                }
            }
        }

        assertEquals(AppSettings(PORTUGUESE_PT, Appearance.SYSTEM, LOCAL), start(locale = "pt-PT").settings.value)
    }

    @Test
    fun damagedFileGivesTheDefaultsAndCanBeWrittenAgain() {
        file.writeBytes(ByteArray(64) { -1 })
        val repository = start()
        assertEquals(AppSettings(ENGLISH, Appearance.SYSTEM, LOCAL), repository.settings.value)

        run { repository.setAppearance(Appearance.LIGHT) }

        assertEquals(Appearance.LIGHT, start().settings.value.appearance)
    }

    @Test
    fun fileThatCannotBeReadGivesTheDefaultsAndLosesNothing() {
        val first = start()
        run { first.setLanguage(PORTUGUESE_PT) }
        stop()
        val aside = File(folder.root, "aside").also { file.renameTo(it) }
        file.mkdir()

        val repository = start()
        assertEquals(ENGLISH, repository.languageNow)
        assertThrows(IOException::class.java) { run { repository.setAppearance(Appearance.DARK) } }
        assertEquals(Appearance.SYSTEM, repository.settings.value.appearance)

        file.delete()
        aside.renameTo(file)
        run { repository.setAppearance(Appearance.DARK) }
        assertEquals(AppSettings(PORTUGUESE_PT, Appearance.DARK, LOCAL), repository.settings.value)
    }

    @Test
    fun choiceCancelledWhileItIsWrittenIsPublishedToo() {
        listOf<(Gate) -> Unit>({ onWrite = it::pass }, { onWritten = it::pass }).forEach { hold ->
            file.delete()
            val repository = start()
            val gate = Gate()
            hold(gate)
            run {
                val caller = launch { repository.setAppearance(Appearance.DARK) }
                gate.awaitArrival()
                assertEquals("Answers at once, even now", ENGLISH, repository.languageNow)
                caller.cancel()
                gate.open()
                caller.join()
            }

            assertEquals(Appearance.DARK, repository.settings.value.appearance)
            assertEquals(Appearance.DARK, start().settings.value.appearance)
            onWrite = {}
            onWritten = {}
        }
    }

    @Test
    fun choicesMadeAtTheSameTimeAreAllKept() = repeat(50) {
        onWritten = {}
        file.delete()
        val repository = start()
        val gate = Gate()
        var held = false
        onWritten = {
            if (!held) {
                held = true
                gate.pass()
            }
        }
        run {
            val first = launch { repository.setAppearance(Appearance.DARK) }
            gate.awaitArrival()
            val second = launch(start = CoroutineStart.UNDISPATCHED) { repository.setLanguage(PORTUGUESE_PT) }
            gate.open()
            first.join()
            second.join()
        }

        val expected = AppSettings(PORTUGUESE_PT, Appearance.DARK, LOCAL)
        assertEquals(expected, repository.settings.value)
        assertEquals(expected, start().settings.value)
    }
}
