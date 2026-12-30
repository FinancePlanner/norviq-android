package org.norviq.core.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.Text
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertHasClickAction
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.isHeading
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.dp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.norviq.core.designsystem.ComposeTest
import org.norviq.core.designsystem.R as Ds
import org.norviq.core.designsystem.component.ToastStyle
import org.norviq.core.model.auth.OAuthProvider
import org.norviq.core.ui.auth.SocialAuthButton
import org.norviq.core.ui.onboarding.OnboardingActionBar
import org.norviq.core.ui.onboarding.OnboardingNavBar
import org.norviq.core.ui.onboarding.OnboardingPrimaryButton
import org.norviq.core.ui.onboarding.OnboardingQuestionHeader
import org.norviq.core.ui.onboarding.OnboardingStepScaffold
import org.robolectric.annotation.Config

private val isButton = SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Button)
private val isLoading = SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, "Loading…")

class Stage1ComponentTest : ComposeTest() {
    private var presses = 0
    private var backs = 0

    @Test
    fun eachProviderHasAButtonWithItsNameAndItsTag() {
        show { Column { OAuthProvider.entries.forEach { SocialAuthButton(it, onClick = { presses++ }) } } }

        listOf("apple" to "Apple", "google" to "Google", "x" to "X").forEach { (tag, name) ->
            compose.onNodeWithTag("socialAuth.$tag")
                .assert(isButton)
                .assertCanBeTapped()
                .assert(SemanticsMatcher("is called Continue with $name") { it.spoken() == "Continue with $name" })
                .performClick()
        }
        assertEquals(3, presses)
    }

    @Test
    fun aDisabledSocialButtonCannotBePressed() {
        show { SocialAuthButton(OAuthProvider.APPLE, onClick = { presses++ }, enabled = false) }

        compose.onNodeWithTag("socialAuth.apple").assertIsNotEnabled().performClick()

        assertEquals(0, presses)
    }

    @Test
    fun thePrimaryButtonIsPressed() {
        show { OnboardingPrimaryButton("Get started", onClick = { presses++ }, showsArrow = true) }

        compose.onNodeWithText("Get started").assert(isButton).assertIsEnabled().assertCanBeTapped().performClick()

        assertEquals(1, presses)
    }

    @Test
    fun aDisabledPrimaryButtonCannotBePressed() {
        show { OnboardingPrimaryButton("Get started", onClick = { presses++ }, enabled = false) }

        compose.onNodeWithText("Get started").assertIsNotEnabled().performClick()

        assertEquals(0, presses)
    }

    @Test
    fun aLoadingPrimaryButtonSaysSoAndCannotBePressed() {
        show { OnboardingPrimaryButton("Get started", onClick = { presses++ }, loading = true) }

        compose.onNodeWithText("Get started").assert(isLoading).assertIsNotEnabled().performClick()

        assertEquals(0, presses)
    }

    @Test
    fun theActionBarPressesItsPrimaryAndDrawsWhatLeadsIt() {
        show { OnboardingActionBar("Continue", onPrimary = { presses++ }) { Text("Skip") } }

        compose.onNodeWithText("Skip").assertIsDisplayed()
        compose.onNodeWithText("Continue").assertCanBeTapped().performClick()

        assertEquals(1, presses)
    }

    @Test
    fun theTitlesOfAQuestionAndOfTheBarAreHeadings() {
        show {
            Column {
                OnboardingNavBar("Import Stocks", Ds.drawable.ds_ic_info, onBack = { backs++ })
                OnboardingQuestionHeader("Wealth", "What brings you to Norviq?", subtitle = "Pick all that apply.")
            }
        }

        compose.onNodeWithText("Import Stocks").assert(isHeading())
        compose.onNodeWithText("What brings you to Norviq?").assert(isHeading())
        compose.onNodeWithText("Back").assert(isButton).assertCanBeTapped().performClick()
        assertEquals(1, backs)
    }

    /** 20 above the text and 12 below it, as on iOS. The room of the touch target comes out of those. */
    @Test
    fun theBarHasTheMeasuresOfIos() = barHasTheMeasuresOfIos(fontScale = 1f)

    @Test
    fun theBarHasTheMeasuresOfIosWithLargeText() = barHasTheMeasuresOfIos(fontScale = 2f)

    private fun barHasTheMeasuresOfIos(fontScale: Float) {
        show(fontScale = fontScale) {
            OnboardingNavBar("Go", Ds.drawable.ds_ic_info, onBack = {}, Modifier.testTag("bar"))
        }

        val title = compose.onNodeWithText("Go").getBoundsInRoot()
        val back = compose.onNodeWithText("Back").getBoundsInRoot()
        val bar = compose.onNodeWithTag("bar").getBoundsInRoot()

        assertEquals(20f, (title.top - bar.top).value, 1f)
        assertEquals(((title.top + title.bottom) / 2).value, ((back.top + back.bottom) / 2).value, 1f)
        assertTrue("$back", (back.bottom - back.top).value >= 48f)
        // The bar ends 12 below the text, or with the touch target if that reaches further.
        assertEquals(maxOf((title.bottom + 12.dp).value, back.bottom.value), bar.bottom.value, 2f)
    }

    @Test
    fun theScaffoldGoesBackAndOn() {
        scaffold()

        compose.onNodeWithText("Back").performClick()
        compose.onNodeWithTag("onboardingPrimaryActionButton").assert(isButton).assertCanBeTapped().performClick()

        assertEquals(1, backs)
        assertEquals(1, presses)
    }

    /** iOS disables its footer button only when it is not enabled, so a second tap sends the request again. */
    @Test
    fun theScaffoldButtonIsBlockedWhileItLoads() {
        scaffold(loading = true)

        compose.onNodeWithTag("onboardingPrimaryActionButton").assert(isLoading).assertIsNotEnabled().performClick()

        assertEquals(0, presses)
    }

    @Test
    fun theScaffoldButtonIsBlockedWhenItIsNotEnabled() {
        scaffold(enabled = false)

        compose.onNodeWithTag("onboardingPrimaryActionButton").assertIsNotEnabled().performClick()

        assertEquals(0, presses)
    }

    @Test
    fun theScaffoldShowsItsBanner() {
        show {
            OnboardingStepScaffold(
                "Import Stocks",
                Ds.drawable.ds_ic_info,
                onBack = {},
                banner = ToastMessage(UiText.Raw("Imported."), ToastStyle.SUCCESS),
                footer = { Text("Own footer") }
            ) { Text("Content") }
        }

        compose.onNodeWithContentDescription("Success. Imported.").assertIsDisplayed()
        compose.onNodeWithText("Own footer").assertIsDisplayed()
        compose.onNodeWithTag("onboardingPrimaryActionButton").assertDoesNotExist()
    }

    @Test
    @Config(qualifiers = "w320dp-h640dp-xhdpi")
    fun nothingIsCutOrBrokenInAWordOnASmallPhoneWithLargeText() {
        show(fontScale = 2f) {
            Column(Modifier.fillMaxWidth()) {
                OnboardingNavBar("Import Expenses", Ds.drawable.ds_ic_info, onBack = {})
                OAuthProvider.entries.forEach { SocialAuthButton(it, onClick = {}) }
                OnboardingPrimaryButton("Continue with limited Norviq", onClick = {}, showsArrow = true)
            }
        }

        compose.onRoot(useUnmergedTree = true).fetchSemanticsNode().texts().forEach { layout ->
            val text = layout.layoutInput.text.text
            // Not `hasVisualOverflow`: a plain Text reports its paragraph as wide as the room that it was offered.
            assertFalse("$text is cut", layout.didOverflowHeight)
            val widest = (0 until layout.lineCount).maxOf { layout.getLineRight(it) - layout.getLineLeft(it) }
            assertTrue("$text is wider than its place", widest <= layout.size.width + 1)
            val broken = (0 until layout.lineCount - 1).map { layout.getLineEnd(it) }
                .filter { text[it - 1].isLetter() && text[it].isLetter() }
            assertEquals("$text is broken inside a word", emptyList<Int>(), broken)
        }
    }

    @Test
    fun aTextOfAViewModelIsReadOnAScreen() {
        show { Text(UiText.Res(R.string.arg_s_plan, listOf("Ana")).asString()) }

        compose.onNodeWithText("Ana's plan").assertIsDisplayed()
    }

    @Test
    fun nothingCoversAScreenUnlessTheAppSaysSo() {
        var covered: Boolean? = null

        show { covered = LocalAppCovered.current }

        compose.runOnIdle { assertEquals(false, covered) }
    }

    @Test
    fun aButtonNamesNoPictureOfItsOwn() {
        show { OnboardingPrimaryButton("Get started", onClick = {}, showsArrow = true) }

        compose.onNodeWithText("Get started").assertHasClickAction()
            .assert(SemanticsMatcher.keyNotDefined(SemanticsProperties.ContentDescription))
    }

    private fun scaffold(enabled: Boolean = true, loading: Boolean = false) = show {
        OnboardingStepScaffold(
            "Import Stocks",
            Ds.drawable.ds_ic_info,
            onBack = { backs++ },
            primaryActionTitle = "Continue",
            onPrimaryAction = { presses++ },
            primaryEnabled = enabled,
            primaryLoading = loading
        ) { Text("Content") }
    }

    private fun SemanticsNode.spoken() = config.getOrNull(SemanticsProperties.Text)?.joinToString()

    private fun SemanticsNode.texts(): List<TextLayoutResult> {
        val own = mutableListOf<TextLayoutResult>()
        config.getOrNull(SemanticsActions.GetTextLayoutResult)?.action?.invoke(own)
        return own + children.flatMap { it.texts() }
    }
}
