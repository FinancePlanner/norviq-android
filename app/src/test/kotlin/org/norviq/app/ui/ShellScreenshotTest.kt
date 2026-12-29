package org.norviq.app.ui

import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isSelectable
import androidx.compose.ui.test.junit4.v2.createEmptyComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ActivityScenario
import com.github.takahirom.roborazzi.captureRoboImage
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.norviq.app.MainUiState
import org.norviq.app.Phase
import org.norviq.core.common.AppEnvironment
import org.norviq.core.common.AppLanguage
import org.norviq.core.common.Appearance
import org.norviq.core.designsystem.theme.NorviqTheme
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

private const val PHONE = "w360dp-h800dp-xhdpi"

/** High enough for everything a hub has. */
private const val HIGH_PHONE = "w360dp-h1300dp-xhdpi"

/** The shell as a phone and a tablet show it, light and dark, in both languages. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class ShellScreenshotTest {
    @get:Rule
    val compose = createEmptyComposeRule()

    private enum class Look(val appearance: Appearance, val language: AppLanguage, val fontScale: Float = 1f) {
        LIGHT_EN(Appearance.LIGHT, AppLanguage.ENGLISH),
        LIGHT_PT(Appearance.LIGHT, AppLanguage.PORTUGUESE_PT),
        DARK_EN(Appearance.DARK, AppLanguage.ENGLISH),
        DARK_PT(Appearance.DARK, AppLanguage.PORTUGUESE_PT),
        LARGE_PT(Appearance.LIGHT, AppLanguage.PORTUGUESE_PT, fontScale = 2f)
    }

    private fun capture(name: String, look: Look, before: () -> Unit = {}, content: @Composable () -> Unit) {
        RuntimeEnvironment.setQualifiers(if (look.language == AppLanguage.ENGLISH) "+en" else "+pt-rPT")
        RuntimeEnvironment.setFontScale(look.fontScale)
        ActivityScenario.launch(ComponentActivity::class.java).use { scenario ->
            scenario.onActivity {
                it.setContent {
                    NorviqTheme(look.appearance) { Surface(color = NorviqTheme.colors.page, content = content) }
                }
            }
            before()
            compose.waitForIdle()
            compose.onRoot().captureRoboImage("src/test/snapshots/${name}_${look.name.lowercase()}.png")
        }
    }

    /** [path] is a tab and then a row in it, by what they are called in the language of [look]. */
    private fun captureShell(name: String, look: Look, vararg path: String) = capture(
        name,
        look,
        before = {
            path.firstOrNull()?.let { compose.onNode(hasText(it) and isSelectable()).performClick() }
            path.drop(1).forEach { compose.onNodeWithText(it).performScrollTo().performClick() }
        }
    ) {
        TabShell("0.1.0", onOpenDebugMenu = {}, groupsEnabled = true, socialEnabled = true)
    }

    @Test
    @Config(qualifiers = HIGH_PHONE)
    fun plan() {
        captureShell("plan", Look.LIGHT_EN, "Plan")
        captureShell("plan", Look.LIGHT_PT, "Plano")
        captureShell("plan", Look.DARK_EN, "Plan")
        captureShell("plan", Look.DARK_PT, "Plano")
    }

    @Test
    @Config(qualifiers = HIGH_PHONE)
    fun more() {
        captureShell("more", Look.LIGHT_EN, "More")
        captureShell("more", Look.LIGHT_PT, "Mais")
        captureShell("more", Look.DARK_EN, "More")
        captureShell("more", Look.DARK_PT, "Mais")
    }

    @Test
    @Config(qualifiers = "w360dp-h2200dp-xhdpi")
    fun largeText() {
        captureShell("plan", Look.LARGE_PT, "Plano")
        captureShell("more", Look.LARGE_PT, "Mais")
        captureShell("placeholder", Look.LARGE_PT, "Plano", "Dimensionamento terminal")
    }

    @Test
    @Config(qualifiers = PHONE)
    fun placeholders() {
        captureShell("today", Look.LIGHT_EN)
        captureShell("today", Look.DARK_PT)
        captureShell("placeholder", Look.LIGHT_EN, "Plan", "Tax strategy")
        captureShell("placeholder", Look.DARK_PT, "Plano", "Estratégia fiscal")
    }

    @Test
    @Config(qualifiers = "w600dp-h900dp-xhdpi")
    fun wide() {
        captureShell("wide_more", Look.LIGHT_EN, "More")
        captureShell("wide_plan", Look.DARK_PT, "Plano")
        captureShell("wide_plan", Look.LARGE_PT, "Plano")
    }

    @Test
    @Config(qualifiers = PHONE)
    fun signedOut() {
        captureSignedOut(Look.LIGHT_EN)
        captureSignedOut(Look.DARK_PT)
        captureSignedOut(Look.LARGE_PT)
    }

    private fun captureSignedOut(look: Look) = capture("signed_out", look) {
        SignedOutScreen(
            isLeaving = false,
            environment = AppEnvironment.STAGING,
            environmentFailed = look != Look.LIGHT_EN
        )
    }

    @Test
    @Config(qualifiers = "w360dp-h1000dp-xhdpi")
    fun debugMenu() {
        captureDebugMenu(Look.LIGHT_EN)
        captureDebugMenu(Look.DARK_PT)
        captureDebugMenu(Look.LARGE_PT)
    }

    private fun captureDebugMenu(look: Look) = capture("debug_menu", look) {
        val state =
            MainUiState(Phase.SIGNED_IN, look.appearance, look.language, AppEnvironment.STAGING, sessionId = "Alice")
        Column(Modifier.padding(top = 16.dp)) {
            DebugMenuContent(state, DebugActions(AppEnvironment.entries, {}, {}, {}, {}))
        }
    }
}
