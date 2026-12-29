package org.norviq.core.designsystem

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.dp
import com.github.takahirom.roborazzi.captureRoboImage
import java.time.LocalDate
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.norviq.core.common.Appearance
import org.norviq.core.designsystem.component.AsOfText
import org.norviq.core.designsystem.component.ChartRange
import org.norviq.core.designsystem.component.DeltaText
import org.norviq.core.designsystem.component.ErrorRetry
import org.norviq.core.designsystem.component.FormErrorBanner
import org.norviq.core.designsystem.component.MetricTile
import org.norviq.core.designsystem.component.MetricTone
import org.norviq.core.designsystem.component.MetricValueStyle
import org.norviq.core.designsystem.component.MoneyText
import org.norviq.core.designsystem.component.NorviqButton
import org.norviq.core.designsystem.component.NorviqCard
import org.norviq.core.designsystem.component.NorviqTextField
import org.norviq.core.designsystem.component.Overline
import org.norviq.core.designsystem.component.ProGate
import org.norviq.core.designsystem.component.RangePicker
import org.norviq.core.designsystem.component.Section
import org.norviq.core.designsystem.component.StatusChip
import org.norviq.core.designsystem.component.Trend
import org.norviq.core.designsystem.theme.NorviqTheme
import org.robolectric.annotation.Config

/** Every component on a 360dp phone, light and dark, at font scale 1.0 and 2.0 at least. */
class ComponentScreenshotTest : ComposeTest() {
    @Test
    fun typography() = capture("typography") {
        val type = NorviqTheme.typography
        Text("Good morning, Ana", style = type.pageTitle)
        Text("€48,432.05", style = type.displayNumber)
        listOf(
            "Title 1" to type.title1,
            "Title 2" to type.title2,
            "Title 3" to type.title3,
            "Body" to type.body,
            "Subhead" to type.subhead,
            "Footnote" to type.footnote,
            "Caption" to type.caption,
            "Caption 2" to type.caption2
        ).forEach { (name, style) -> Text(name, style = style) }
        Overline("Growth share")
    }

    @Test
    fun button() = capture("button") {
        NorviqButton("Create your account", onClick = {})
        NorviqButton("Create your account", onClick = {}, loading = true)
        NorviqButton("Create your account", onClick = {}, enabled = false)
    }

    @Test
    fun card() = capture("card") {
        NorviqCard(Modifier.fillMaxWidth()) {
            Text("Card")
            NorviqCard(Modifier.fillMaxWidth(), elevated = true) { Text("Elevated") }
        }
    }

    @Test
    fun textField() = capture("text_field") {
        NorviqTextField("", {}, label = "Email")
        NorviqTextField("ana.maria.albuquerque@example.com", {}, label = "Email")
        NorviqTextField("ana@", {}, label = "Email", error = "Enter a valid email, such as name@example.com.")
    }

    @Test
    @Suppress("DEPRECATION") // As in NorviqTextField.
    fun textFieldWithIcons() = capture("text_field_icons") {
        NorviqTextField("correct horse", {}, "Password", masked = true, trailingIcon = { Dot() })
        NorviqTextField("AAPL", {}, "Search", leadingIcon = { Dot() })
        NorviqTextField("ana@example.com", {}, "Email", enabled = false)
    }

    @Composable
    private fun Dot() = Icon(painterResource(R.drawable.ds_ic_error), contentDescription = null)

    @Test
    fun messages() = capture("messages") {
        FormErrorBanner("Wrong email or password. Try again, or reset your password.")
        ErrorRetry("The server did not answer. Check your connection.", onRetry = {})
    }

    @Test
    fun changes() = capture("changes") { Changes() }

    @Test
    @Config(application = RightToLeftApp::class, qualifiers = "+ar-rEG-ldrtl")
    fun changesOnARightToLeftPhone() = capture("changes_rtl") { Changes() }

    @Composable
    private fun ColumnScope.Changes() {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            StatusChip("3.2%", Trend.GAIN)
            StatusChip("1.1%", Trend.LOSS)
            StatusChip("0.0%", Trend.FLAT)
        }
        MoneyText(48432.05, "USD")
        MoneyText(null, "USD")
        MoneyText(1234.5, currencyCode = null)
        DeltaText(0.0321, "1 year", amount = 13480.1, currencyCode = "EUR")
        DeltaText(-0.0291, "vs previous close", amount = -168.78, currencyCode = "USD")
        DeltaText(0.0004, "today")
        val today = LocalDate.parse("2026-11-11")
        AsOfText(today, today)
        AsOfText(today.minusDays(5), today)
    }

    @Test
    @Config(qualifiers = "+pt-rPT")
    fun changesInPortuguese() = capture("changes_pt") {
        MoneyText(48432.05, "USD")
        DeltaText(-0.0291, "face ao fecho anterior", amount = -13480.1, currencyCode = "EUR")
        val today = LocalDate.parse("2026-11-11")
        AsOfText(today.minusDays(5), today)
        ErrorRetry("O servidor não respondeu.", onRetry = {})
        ProGate(locked = true, onUpgrade = {}) { Text("Impostos") }
    }

    @Test
    fun metricTile() = capture("metric_tile") { MetricTiles() }

    @Test
    @Config(application = RightToLeftApp::class, qualifiers = "+ar-rEG-ldrtl")
    fun metricTileOnARightToLeftPhone() = capture("metric_tile_rtl") { MetricTiles() }

    @Composable
    private fun ColumnScope.MetricTiles() {
        MetricTile("Net worth", value = "€1,240,000.00", caption = "As of 11 Nov 2026")
        Tiles {
            MetricTile("Gain", "+€13,480.10", it, tone = MetricTone.GAIN)
            MetricTile("Over budget", "−€168.78", it, caption = "3 categories", tone = MetricTone.LOSS)
        }
        Tiles {
            MetricTile("Positions", "12", it, valueStyle = MetricValueStyle.COMPACT)
            MetricTile("Avg / position", "48 432,05 US$", it, valueStyle = MetricValueStyle.COMPACT)
            MetricTile("Cash", "—", it, valueStyle = MetricValueStyle.COMPACT, tone = MetricTone.WARNING)
        }
    }

    @Composable
    private fun Tiles(tiles: @Composable (Modifier) -> Unit) {
        Row(Modifier.height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            tiles(Modifier.weight(1f).fillMaxHeight())
        }
    }

    @Test
    fun rangePicker() = capture("range_picker") {
        RangePicker(ChartRange.PORTFOLIO, ChartRange.ONE_MONTH, {}, label = "Chart range")
        RangePicker(ChartRange.STOCK, ChartRange.ONE_DAY, {}, label = "Chart range")
        RangePicker(ChartRange.CRYPTO, ChartRange.YTD, {}, label = "Chart range")
    }

    @Test
    fun section() = capture("section") {
        Section("Recent activity", action = { StatusChip("3.2%", Trend.GAIN) }) { Text("Rent") }
    }

    @Test
    fun proGate() = capture("pro_gate") { LockedCards() }

    /**
     * Android 11 has no blur. Its pictures are compared on a Mac only: on Linux it draws the edge of a round corner a
     * little differently, by what no eye sees. Every other picture is the same on both.
     */
    @Test
    @Config(sdk = [30])
    fun proGateWithoutBlur() {
        assumeTrue("Drawn on a Mac", System.getProperty("os.name") == "Mac OS X")
        capture("pro_gate_api30") { LockedCards() }
    }

    @Composable
    private fun LockedCards() {
        ProGate(locked = true, onUpgrade = {}) {
            MetricTile("Net worth", value = "€1,240,000.00", caption = "As of 11 Nov 2026")
            Text("€48,432.05", style = NorviqTheme.typography.displayNumber)
            DeltaText(0.0321, "1 year", amount = 13480.1, currencyCode = "EUR")
        }
        // Lower than the prompt.
        ProGate(locked = true, onUpgrade = {}) { Text("€48,432.05") }
    }

    /** The largest figures, clear of the prompt. No digit may be readable. */
    @Test
    fun proGateFigures() = capture("pro_gate_figures", fontScales = listOf(1f, 1.3f, 2f)) {
        ProGate(locked = true, onUpgrade = {}) {
            Column(Modifier.fillMaxWidth().height(560.dp)) {
                listOf("€17.05", "€1,240", "+42.7%").forEach {
                    Text(it, style = NorviqTheme.typography.displayNumber)
                }
            }
        }
    }

    private fun capture(
        name: String,
        fontScales: List<Float> = listOf(1f, 2f),
        content: @Composable ColumnScope.() -> Unit
    ) {
        var variant by mutableStateOf(Appearance.LIGHT to 1f)
        show({ variant }) {
            Column(
                Modifier.testTag(name).fillMaxWidth().background(NorviqTheme.colors.page).padding(16.dp),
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
