package org.norviq.core.datastore

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import java.io.File
import java.io.IOException
import java.util.Locale
import java.util.concurrent.CopyOnWriteArrayList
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
    private val log = CopyOnWriteArrayList<String>()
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
    private fun start(
        buildType: String = "debug",
        locale: String = "en-US",
        languages: SystemLanguages = android12(locale)
    ): SettingsRepository {
        stop()
        process = Job()
        val real = settingsStore(CoroutineScope(process + dispatchers.io), log::add) { file }
        val hooked =
            object : DataStore<Preferences> by real {
                override suspend fun updateData(transform: suspend (t: Preferences) -> Preferences) =
                    real.updateData { transform(it).also { onWrite() } }.also { onWritten() }
            }
        return DataStoreSettingsRepository(hooked, buildType, languages, log::add)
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
            settingsStore(CoroutineScope(process + dispatchers.io), log::add) { file }.updateData {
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
        assertEquals(listOf("Settings damaged: androidx.datastore.core.CorruptionException"), log)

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
        // The class alone: the message holds the path.
        assertEquals(listOf("Settings not read: java.io.IOException"), log)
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

    @Test
    fun whileNothingIsChosenTheLanguageFollowsThePhone() =
        listOf(android12("en-US"), android13("en-US")).forEach { android ->
            file.delete()
            val repository = start(languages = android)
            assertEquals(ENGLISH, repository.languageNow)

            android.phone = Locale.forLanguageTag("pt-PT")
            assertEquals("Not before it is asked", ENGLISH, repository.languageNow)
            repository.refreshLanguage()

            assertEquals(PORTUGUESE_PT, repository.languageNow)
            assertEquals(PORTUGUESE_PT, repository.settings.value.language)
        }

    @Test
    fun aChoiceIsKeptByAndroidWhereAndroidHasAPlaceForIt() {
        val android = android13("en-US")
        val repository = start(languages = android)

        run { repository.setLanguage(PORTUGUESE_PT) }

        assertEquals(PORTUGUESE_PT, repository.languageNow)
        assertEquals("pt-PT", android.choice?.toLanguageTag())
        assertEquals(PORTUGUESE_PT, start(languages = android).languageNow)
        // Nothing is left behind that could disagree later.
        android.choice = null
        assertEquals(ENGLISH, start(languages = android).languageNow)
    }

    @Test
    fun aChangeInAndroidsSettingsIsTakenOver() {
        val android = android13("pt-PT")
        val repository = start(languages = android)
        run {
            repository.setLanguage(ENGLISH)
            repository.setAppearance(Appearance.DARK)
        }

        listOf("pt-PT" to PORTUGUESE_PT, "en" to ENGLISH, "fr" to ENGLISH, null to PORTUGUESE_PT)
            .forEach { (tag, language) ->
                android.choice = tag?.let(Locale::forLanguageTag)
                repository.refreshLanguage()

                assertEquals("$tag", AppSettings(language, Appearance.DARK, LOCAL), repository.settings.value)
                assertEquals("$tag, after a restart", language, start(languages = android).languageNow)
            }
    }

    @Test
    fun aChoiceMadeBeforeAndroid13IsHandedOverOnce() {
        val before = start()
        run {
            before.setLanguage(PORTUGUESE_PT)
            before.setAppearance(Appearance.DARK)
        }

        val android = android13("en-US")
        assertEquals(AppSettings(PORTUGUESE_PT, Appearance.DARK, LOCAL), start(languages = android).settings.value)
        assertEquals("pt-PT", android.choice?.toLanguageTag())

        // Android's settings: back to the language of the phone.
        android.choice = null
        assertEquals(ENGLISH, start(languages = android).languageNow)
    }

    /** The disk is full, for example. */
    @Test
    fun aHandoverThatCannotBeSavedLosesNothingAndIsMadeUpFor() {
        val before = start()
        run {
            before.setLanguage(PORTUGUESE_PT)
            before.setAppearance(Appearance.DARK)
            before.setEnvironment(STAGING)
        }

        val android = android13("en-US")
        onWrite = { throw IOException("/data/user/0 is full") }
        val repository = start(languages = android)
        assertEquals(AppSettings(PORTUGUESE_PT, Appearance.DARK, STAGING), repository.settings.value)
        assertEquals("pt-PT", android.choice?.toLanguageTag())
        assertEquals(listOf("Language not handed over: java.io.IOException"), log)

        // From here on the language in the file is out of date.
        onWrite = {}
        run {
            repository.setLanguage(ENGLISH)
            repository.setAppearance(Appearance.LIGHT)
        }
        val chosen = AppSettings(ENGLISH, Appearance.LIGHT, STAGING)
        assertEquals(chosen, repository.settings.value)
        assertEquals(chosen, start(languages = android).settings.value)
        android.choice = null
        android.phone = Locale.forLanguageTag("en-US")
        assertEquals("And it is no longer there", ENGLISH, start(languages = android).languageNow)
    }

    @Test
    fun aLanguageSetInAndroidWinsOverTheOneFromBefore() {
        val before = start()
        run { before.setLanguage(PORTUGUESE_PT) }

        assertEquals(ENGLISH, start(languages = android13("pt-PT", choice = "en")).languageNow)
    }

    /** Android 13 is the first version that keeps a language for each app. */
    private class FakeLanguages(phone: String, override val keepsAChoice: Boolean, choice: String? = null) :
        SystemLanguages {
        override var phone: Locale = Locale.forLanguageTag(phone)
        override var choice: Locale? = choice?.let(Locale::forLanguageTag)
            set(locale) {
                check(keepsAChoice) { "There is no such setting" }
                field = locale
            }
    }

    private fun android12(phone: String) = FakeLanguages(phone, keepsAChoice = false)

    private fun android13(phone: String, choice: String? = null) = FakeLanguages(phone, keepsAChoice = true, choice)
}
