package org.norviq.app

import android.app.LocaleManager
import android.content.res.Configuration
import android.os.Build
import android.os.LocaleList
import android.os.ParcelFileDescriptor
import android.view.Surface
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createEmptyComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.test.core.app.ActivityScenario
import androidx.test.platform.app.InstrumentationRegistry
import java.time.LocalDate
import java.util.Locale
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.norviq.core.common.AppLanguage
import org.norviq.core.common.AppLanguage.ENGLISH
import org.norviq.core.common.AppLanguage.PORTUGUESE_PT
import org.norviq.core.designsystem.component.AsOfText
import org.norviq.core.designsystem.theme.NorviqTheme
import org.norviq.core.ui.R as Strings

private const val WAIT_MILLIS = 20_000L

/** The app in one language on a phone in another: these run on a phone in English. */
@OptIn(ExperimentalTestApi::class, ExperimentalMaterial3Api::class)
class AppLanguageTest {
    @get:Rule
    val compose = createEmptyComposeRule()
    private val device = InstrumentationRegistry.getInstrumentation().uiAutomation
    private val settings = graph.settings()

    @Before
    fun startInEnglish() {
        assertEquals("The phone's own", "en", Locale.getDefault().language)
        choose(ENGLISH)
    }

    @After
    fun putBack() {
        shell("settings put system font_scale 1.0")
        device.setRotation(Surface.ROTATION_0)
        choose(ENGLISH)
    }

    private fun choose(language: AppLanguage) = runBlocking { settings.setLanguage(language) }

    private fun shell(command: String) =
        ParcelFileDescriptor.AutoCloseInputStream(device.executeShellCommand(command)).use { it.readBytes() }

    private fun configuration(app: ActivityScenario<MainActivity>): Configuration {
        lateinit var found: Configuration
        app.onActivity { found = it.resources.configuration }
        return found
    }

    /** Every place a text can come from, put into the app's own activity. */
    @Composable
    private fun Everything() = NorviqTheme {
        Column {
            Text(stringResource(R.string.app_sign_out))
            Text(pluralStringResource(Strings.plurals.arg_pages, 2, 2))
            AsOfText(LocalDate.of(2026, 9, 1), LocalDate.of(2026, 9, 1))
            Text("locale ${LocalConfiguration.current.locales[0].toLanguageTag()}")
        }
        AlertDialog(
            onDismissRequest = {},
            confirmButton = {},
            title = { Text("dialog ${stringResource(R.string.app_sign_out)}") }
        )
        ModalBottomSheet(onDismissRequest = {}) {
            Text("sheet ${pluralStringResource(Strings.plurals.arg_pages, 1, 1)}")
        }
    }

    private fun assertAllPortuguese(app: ActivityScenario<MainActivity>) {
        app.onActivity { it.setContent { Everything() } }
        compose.waitUntilExactlyOneExists(hasText("sheet 1 página"), WAIT_MILLIS)
        listOf("Terminar sessão", "2 páginas", "locale pt-PT", "dialog Terminar sessão").forEach {
            compose.onNodeWithText(it).assertExists()
        }
        compose.onNodeWithText("set.", substring = true).assertExists()
        // Material's own word, for the handle of the sheet.
        compose.waitUntilAtLeastOneExists(hasContentDescription("arrastar", substring = true, ignoreCase = true))
    }

    @Test
    fun aChoiceChangesEveryTextAtOnceAndSurvivesARotation() = launchApp().use { app ->
        compose.waitUntilExactlyOneExists(hasText("Signed out"), WAIT_MILLIS)

        choose(PORTUGUESE_PT)
        compose.waitUntilExactlyOneExists(hasText("Sessão terminada"), WAIT_MILLIS)
        assertAllPortuguese(app)

        device.setRotation(Surface.ROTATION_90)
        compose.waitUntil(WAIT_MILLIS) { configuration(app).orientation == Configuration.ORIENTATION_LANDSCAPE }
        compose.waitUntilExactlyOneExists(hasText("Sessão terminada"), WAIT_MILLIS)
        assertAllPortuguese(app)
    }

    /** Only the language is fixed. The rest of the configuration still comes from the phone. */
    @Test
    fun aLargerFontStillReachesTheApp() = launchApp().use { app ->
        choose(PORTUGUESE_PT)
        compose.waitUntilExactlyOneExists(hasText("Sessão terminada"), WAIT_MILLIS)

        shell("settings put system font_scale 1.3")

        compose.waitUntil(WAIT_MILLIS) { configuration(app).fontScale == 1.3f }
        compose.waitUntilExactlyOneExists(hasText("Sessão terminada"), WAIT_MILLIS)
    }

    @Test
    fun aChangeInAndroidsSettingsIsTakenOver() {
        assumeTrue(Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU)
        val android = checkNotNull(org.norviq.app.app.getSystemService(LocaleManager::class.java))
        launchApp().use {
            choose(PORTUGUESE_PT)
            compose.waitUntilExactlyOneExists(hasText("Sessão terminada"), WAIT_MILLIS)
            assertEquals("pt-PT", android.applicationLocales.toLanguageTags())

            android.applicationLocales = LocaleList.forLanguageTags("en")
            compose.waitUntilExactlyOneExists(hasText("Signed out"), WAIT_MILLIS)
            assertEquals(ENGLISH, settings.settings.value.language)

            android.applicationLocales = LocaleList.forLanguageTags("pt-PT")
            compose.waitUntilExactlyOneExists(hasText("Sessão terminada"), WAIT_MILLIS)
            assertEquals(PORTUGUESE_PT, settings.settings.value.language)

            // "System default".
            android.applicationLocales = LocaleList.getEmptyLocaleList()
            compose.waitUntilExactlyOneExists(hasText("Signed out"), WAIT_MILLIS)
            assertEquals(ENGLISH, settings.settings.value.language)
        }
    }
}
