package org.norviq.core.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.dp
import com.github.takahirom.roborazzi.captureRoboImage
import org.junit.Test
import org.norviq.core.common.Appearance
import org.norviq.core.designsystem.ComposeTest
import org.norviq.core.designsystem.R as Ds
import org.norviq.core.designsystem.component.NorviqFullLogo
import org.norviq.core.designsystem.component.NorviqLogo
import org.norviq.core.designsystem.component.PageHeader
import org.norviq.core.designsystem.component.StatusChip
import org.norviq.core.designsystem.component.ToastBanner
import org.norviq.core.designsystem.component.ToastStyle
import org.norviq.core.designsystem.component.Trend
import org.norviq.core.designsystem.component.VigFull
import org.norviq.core.designsystem.theme.NorviqTheme
import org.norviq.core.model.auth.OAuthProvider
import org.norviq.core.ui.auth.SocialAuthButton
import org.norviq.core.ui.onboarding.OnboardingActionBar
import org.norviq.core.ui.onboarding.OnboardingNavBar
import org.norviq.core.ui.onboarding.OnboardingPrimaryButton
import org.norviq.core.ui.onboarding.OnboardingQuestionHeader
import org.norviq.core.ui.onboarding.OnboardingStepCard
import org.norviq.core.ui.onboarding.OnboardingStepScaffold
import org.robolectric.annotation.Config

private const val NARROW = "w320dp-h800dp-xhdpi"

/** The building blocks of sign-in and onboarding, light and dark, at font scale 1.0 and 2.0, and on 320 dp. */
class Stage1ComponentScreenshotTest : ComposeTest() {
    @Test
    fun socialAuth() = capture("social_auth") { SocialButtons() }

    @Test
    @Config(qualifiers = NARROW)
    fun socialAuthNarrow() = captureNarrow("social_auth") { SocialButtons() }

    @Test
    fun primaryButton() = capture("primary_button") { PrimaryButtons() }

    @Test
    @Config(qualifiers = NARROW)
    fun primaryButtonNarrow() = captureNarrow("primary_button") { PrimaryButtons() }

    @Test
    fun chrome() = capture("chrome") { Chrome() }

    @Test
    @Config(qualifiers = NARROW)
    fun chromeNarrow() = captureNarrow("chrome") { Chrome() }

    @Test
    fun stepScaffold() = capture("step_scaffold", fill = true) { Scaffold() }

    @Test
    @Config(qualifiers = NARROW)
    fun stepScaffoldNarrow() = captureNarrow("step_scaffold", fill = true) { Scaffold() }

    /** The head of the content, which the banner above lies over. */
    @Test
    fun stepScaffoldWithoutABanner() = capture("step_scaffold_no_banner", fill = true) { Scaffold(banner = null) }

    @Test
    @Config(qualifiers = NARROW)
    fun stepScaffoldWithoutABannerNarrow() =
        captureNarrow("step_scaffold_no_banner", fill = true) { Scaffold(banner = null) }

    @Test
    fun pageHeader() = capture("page_header") { PageHeaders() }

    @Test
    @Config(qualifiers = NARROW)
    fun pageHeaderNarrow() = captureNarrow("page_header") { PageHeaders() }

    @Test
    fun toast() = capture("toast") { Toasts() }

    @Test
    @Config(qualifiers = NARROW)
    fun toastNarrow() = captureNarrow("toast") { Toasts() }

    @Test
    fun logos() = capture("logos", fontScales = listOf(1f)) {
        NorviqFullLogo()
        NorviqLogo()
        VigFull()
    }

    @Composable
    private fun SocialButtons() {
        OAuthProvider.entries.forEach { SocialAuthButton(it, onClick = {}) }
        SocialAuthButton(OAuthProvider.GOOGLE, onClick = {}, enabled = false)
    }

    @Composable
    private fun PrimaryButtons() {
        OnboardingPrimaryButton("Get started", onClick = {}, showsArrow = true)
        OnboardingPrimaryButton("Save my starter plan", onClick = {}, enabled = false)
        // A button that waits has no arrow, also if it has one otherwise.
        OnboardingPrimaryButton("Save my starter plan", onClick = {}, loading = true, showsArrow = true)
    }

    @Composable
    private fun Chrome() {
        OnboardingNavBar("Import Stocks", Ds.drawable.ds_ic_info, onBack = {})
        OnboardingQuestionHeader("Wealth · Plan", "What brings you to Norviq?", subtitle = "Pick all that apply.")
        OnboardingStepCard(Modifier.fillMaxWidth()) {
            Text("Your starter portfolio")
        }
        OnboardingActionBar("Continue", onPrimary = {}, showsArrow = true)
        OnboardingActionBar("Continue", onPrimary = {}, enabled = false) { Text("Skip") }
    }

    @Composable
    private fun Scaffold(
        banner: ToastMessage? = ToastMessage(UiText.Raw("Two holdings imported."), ToastStyle.SUCCESS)
    ) {
        OnboardingStepScaffold(
            title = "Import Stocks",
            icon = Ds.drawable.ds_ic_info,
            onBack = {},
            primaryActionTitle = "Continue",
            onPrimaryAction = {},
            showsArrow = true,
            banner = banner
        ) {
            OnboardingQuestionHeader("Wealth · Import", "Add your holdings", subtitle = "Type them or connect.")
            OnboardingStepCard(Modifier.fillMaxWidth()) { Text("VTI") }
        }
    }

    @Composable
    private fun ColumnScope.PageHeaders() {
        PageHeader("Wealth", "Holdings", subtitle = "Your stock, ETF, and crypto positions")
        PageHeader("Settings · Security", "Security Code", trailing = { StatusChip("3.2%", Trend.GAIN) })
        PageHeader("Wealth · Plan", "Retirement")
    }

    @Composable
    private fun Toasts() {
        ToastBanner("Instructions sent successfully.", ToastStyle.SUCCESS)
        ToastBanner("Could not send reset instructions. Check your connection and try again.", ToastStyle.ERROR)
        ToastBanner("A new code has been sent.", ToastStyle.INFO)
    }

    private fun captureNarrow(name: String, fill: Boolean = false, content: @Composable ColumnScope.() -> Unit) =
        capture("${name}_w320", listOf(2f), fill, content)

    private fun capture(
        name: String,
        fontScales: List<Float> = listOf(1f, 2f),
        fill: Boolean = false,
        content: @Composable ColumnScope.() -> Unit
    ) {
        var variant by mutableStateOf(Appearance.LIGHT to 1f)
        show({ variant }) {
            val size = if (fill) Modifier.fillMaxSize() else Modifier.fillMaxWidth()
            Column(
                Modifier.testTag(name).then(size).background(NorviqTheme.colors.page)
                    .padding(if (fill) 0.dp else 16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) { content() }
        }
        fontScales.forEach { fontScale ->
            listOf(Appearance.LIGHT, Appearance.DARK).forEach { appearance ->
                variant = appearance to fontScale
                compose.waitForIdle()
                val file = "${name}_${appearance.name.lowercase()}_x${"$fontScale".removeSuffix(".0")}.png"
                compose.onNodeWithTag(name).captureRoboImage("src/test/snapshots/$file")
            }
        }
    }
}
