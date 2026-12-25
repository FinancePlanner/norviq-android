package org.norviq.core.designsystem

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Shapes
import androidx.compose.material3.Text
import androidx.compose.material3.Typography
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.Popup
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotSame
import org.junit.Assert.assertSame
import org.junit.Test
import org.norviq.core.common.Appearance
import org.norviq.core.designsystem.component.ChartRange
import org.norviq.core.designsystem.component.DeltaText
import org.norviq.core.designsystem.component.MetricTile
import org.norviq.core.designsystem.component.MoneyText
import org.norviq.core.designsystem.component.RangePicker
import org.norviq.core.designsystem.component.StatusChip
import org.norviq.core.designsystem.component.Trend
import org.norviq.core.designsystem.theme.NorviqTheme
import org.robolectric.annotation.Config

class NorviqThemeTest : ComposeTest() {
    /** The strings are English there, and in a right-to-left paragraph "−€5.00" is drawn "€5.00−". */
    @Test
    @Config(application = RightToLeftApp::class, qualifiers = "+ar-rEG-ldrtl")
    @OptIn(ExperimentalMaterial3Api::class)
    fun everythingIsLeftToRightOnARightToLeftPhone() {
        val directions = mutableMapOf<String, LayoutDirection>()

        @Composable
        fun Note(place: String) {
            directions[place] = LocalLayoutDirection.current
            Text("−€5.00 $place")
        }
        compose.setContent {
            directions["phone"] = LocalLayoutDirection.current
            NorviqTheme {
                Note("page")
                Dialog({}) { Note("dialog") }
                Popup { Note("popup") }
                DropdownMenu(expanded = true, onDismissRequest = {}) { Note("menu") }
                ModalBottomSheet({}) { Note("sheet") }
            }
        }
        compose.waitForIdle()
        assertEquals(LayoutDirection.Rtl, directions.remove("phone"))
        val places = listOf("page", "dialog", "popup", "menu", "sheet")
        assertEquals(places.associateWith { LayoutDirection.Ltr }, directions)
        places.forEach {
            assertEquals(it, LayoutDirection.Ltr, layoutOf("−€5.00 $it").layoutInput.layoutDirection)
        }
    }

    @Test
    fun rightToLeftPhoneShowsTheSamePixels() {
        var phone by mutableStateOf(LayoutDirection.Ltr)
        compose.setContent {
            CompositionLocalProvider(LocalLayoutDirection provides phone) {
                NorviqTheme {
                    Column(Modifier.fillMaxWidth().testTag("page")) {
                        MoneyText(-5.0, "EUR", signed = true)
                        DeltaText(0.032, "1 year", amount = 120.0, currencyCode = "EUR")
                        StatusChip("3.2%", Trend.GAIN)
                        MetricTile("Over budget", "−€168.78", caption = "3 categories")
                        RangePicker(ChartRange.CRYPTO, ChartRange.YTD, {}, label = "Chart range")
                    }
                }
            }
        }
        val leftToRight = pixelsOf("page")
        phone = LayoutDirection.Rtl
        assertArrayEquals(leftToRight, pixelsOf("page"))
    }

    @Test
    fun materialThemeIsBuiltOncePerAppearance() {
        val seen = mutableListOf<Triple<ColorScheme, Shapes, Typography>>()
        var appearance by mutableStateOf(Appearance.LIGHT)
        show({ appearance to 1f }) {
            seen += Triple(MaterialTheme.colorScheme, MaterialTheme.shapes, MaterialTheme.typography)
        }
        listOf(Appearance.DARK, Appearance.LIGHT).forEach {
            appearance = it
            compose.waitForIdle()
        }
        val (light, dark, lightAgain) = seen
        assertNotSame(light.first, dark.first)
        assertSame(light.first, lightAgain.first)
        assertSame(light.second, lightAgain.second)
        assertSame(light.third, lightAgain.third)
    }
}
