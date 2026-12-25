package org.norviq.core.designsystem

import androidx.compose.foundation.layout.Column
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.text.TextLayoutResult
import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Test
import org.norviq.core.common.AppLanguage
import org.norviq.core.designsystem.component.AsOfText
import org.norviq.core.designsystem.component.DeltaText
import org.norviq.core.designsystem.component.MoneyText
import org.norviq.core.designsystem.theme.LightColors
import org.norviq.core.designsystem.theme.currentAppLanguage
import org.robolectric.annotation.Config

class MoneyComponentsTest : ComposeTest() {
    @Test
    fun moneyIsFormatted() {
        show {
            Column {
                MoneyText(48432.05, "USD")
                MoneyText(-5.0, "EUR", signed = true)
                MoneyText(1234.5, currencyCode = null)
            }
        }
        listOf("$48,432.05", "−€5.00", "1,234.50\u00A0—").forEach { compose.onNodeWithText(it).assertExists() }
    }

    @Test
    fun missingMoneyIsADashThatIsSpoken() {
        show { MoneyText(null, "EUR") }
        compose.onNodeWithContentDescription("Not available").assertTextEquals("—")
    }

    @Test
    fun deltaShowsAndSpeaksItsDirection() {
        show {
            Column {
                DeltaText(0.032, "1 year", amount = 120.0, currencyCode = "EUR")
                DeltaText(-0.032, "vs budget", amount = -5.0, currencyCode = null)
                DeltaText(0.0004, "today")
                DeltaText(-0.0005, "")
            }
        }
        assertDelta("up 3.2%, +€120.00 1 year", "▲ +3.2% · +€120.00 1 year", LightColors.gain)
        assertDelta("down 3.2%, −5.00\u00A0— vs budget", "▼ −3.2% · −5.00\u00A0— vs budget", LightColors.loss)
        assertDelta("unchanged 0.0% today", "– 0.0% today", LightColors.flat)
        assertDelta("unchanged 0.0%", "– 0.0%", LightColors.flat)
    }

    /** The arrow comes from another font than the dash. */
    @Test
    fun rowsStayAsHighWhenTheDirectionChanges() {
        show {
            Column {
                DeltaText(0.01, "today")
                DeltaText(0.0, "today")
            }
        }
        val heights =
            listOf("▲ +1.0% today", "– 0.0% today").map { compose.onNodeWithText(it).fetchSemanticsNode().size.height }
        assertEquals(heights[1], heights[0])
    }

    @Test
    @Config(qualifiers = "+pt-rPT")
    fun deltaInPortuguese() {
        show { DeltaText(-0.0291, "1 ano", amount = -1234.5, currencyCode = "EUR") }
        assertDelta(
            "em baixa 2,9%, −1234,50\u00A0€ 1 ano",
            "▼ −2,9% · −1234,50\u00A0€ 1 ano",
            LightColors.loss
        )
    }

    @Test
    fun deltaWithoutANumberIsNotDrawn() {
        show {
            Column {
                DeltaText(null, "1 year", amount = 5.0, currencyCode = "EUR")
                DeltaText(Double.NaN, "1 year")
                DeltaText(0.01, "1 week", amount = Double.NaN, currencyCode = "EUR")
            }
        }
        compose.onAllNodesWithText("1 year", substring = true).assertCountEquals(0)
        compose.onNodeWithText("▲ +1.0% 1 week").assertExists()
    }

    @Test
    fun oldPricesAreMarked() {
        val today = LocalDate.parse("2026-11-11")
        show {
            Column {
                AsOfText(today.minusDays(4), today)
                AsOfText(today.minusDays(5), today)
            }
        }
        compose.onNodeWithText("As of 7 Nov 2026").assertInk(LightColors.textSecondary)
        compose.onNodeWithText("Prices as of 6 Nov 2026").assertInk(LightColors.warning)
    }

    @Test
    @Config(qualifiers = "+pt-rPT")
    fun datesInPortuguese() {
        val today = LocalDate.parse("2026-11-11")
        show {
            Column {
                AsOfText(today, today)
                AsOfText(today.minusDays(5), today)
            }
        }
        compose.onNodeWithText("Em 11 nov. 2026").assertExists()
        compose.onNodeWithText("Preços de 6 nov. 2026").assertExists()
    }

    @Test
    @Config(qualifiers = "+pt-rBR")
    fun numbersFollowTheStringsAndNotTheDevice() {
        var language: AppLanguage? = null
        show {
            language = currentAppLanguage()
            MoneyText(1234.5, "EUR")
        }
        compose.onNodeWithText("1234,50\u00A0€").assertExists()
        assertEquals(AppLanguage.PORTUGUESE_PT, language)
    }

    @Test
    @Config(qualifiers = "+fr-rFR")
    fun languageWithoutATranslationIsEnglish() {
        show { MoneyText(1234.5, "EUR") }
        compose.onNodeWithText("€1,234.50").assertExists()
    }

    private fun assertDelta(spoken: String, shown: String, ink: Color) {
        val node = compose.onNodeWithText(shown)
        node.assert(
            SemanticsMatcher.expectValue(SemanticsProperties.ContentDescription, listOf(spoken))
        ).assertInk(ink)
    }

    private fun SemanticsNodeInteraction.assertInk(color: Color) {
        val results = mutableListOf<TextLayoutResult>()
        performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(results) }
        assertEquals(color, results.single().layoutInput.style.color)
    }
}
