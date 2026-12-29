package org.norviq.core.designsystem

import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.util.Locale
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.float
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.norviq.core.designsystem.theme.ColorTokens
import org.norviq.core.designsystem.theme.DarkColors
import org.norviq.core.designsystem.theme.LightColors
import org.norviq.core.designsystem.theme.MotionTokens
import org.norviq.core.designsystem.theme.NorviqColors
import org.norviq.core.designsystem.theme.NorviqShapes
import org.norviq.core.designsystem.theme.NorviqTypography
import org.norviq.core.designsystem.theme.RadiusTokens
import org.norviq.core.designsystem.theme.SpaceTokens
import org.norviq.core.designsystem.theme.Spacing
import org.norviq.core.designsystem.theme.TokenColor
import org.norviq.core.designsystem.theme.TokenType
import org.norviq.core.designsystem.theme.TypeTokens
import org.norviq.core.designsystem.theme.toMaterial

class ThemeTokensTest {
    private val tokens =
        checkNotNull(javaClass.getResourceAsStream("/tokens.json")).use {
            Json.parseToJsonElement(it.readBytes().decodeToString()).jsonObject
        }

    @Test
    fun everyColourMatchesTokensJson() {
        val expected =
            leaves("color").map { (path, token) -> Triple(path.kotlinName(), token.color(), token.darkColor()) }
        assertEquals(59, expected.size)
        val generated =
            ColorTokens.values().map { (name, value) -> (value as TokenColor).let { Triple(name, it.light, it.dark) } }
        assertEquals(expected.sortedBy { it.first }, generated.sortedBy { it.first })
    }

    @Test
    fun translucentColourPutsAlphaFirst() {
        assertEquals(Color(0x1A80612A), ColorTokens.accentWashIos.light)
        assertEquals(Color(0x1FD8B477), ColorTokens.accentWashIos.dark)
    }

    @Test
    fun everySizeMatchesTokensJson() {
        assertEquals(dimensions("space") { "space" + it.replaceFirstChar(Char::uppercase) }, SpaceTokens.dps())
        assertEquals(dimensions("radius") { it }, RadiusTokens.dps())
        val types =
            tokens.group("type").mapValues { (_, token) ->
                token.jsonObject.getValue("size").value() to token.jsonObject.getValue("lineHeight").value()
            }
        assertEquals(
            types,
            TypeTokens.values().mapValues { (_, value) ->
                (value as TokenType).let { "${it.size}px" to "${it.lineHeight}px" }
            }
        )
    }

    @Test
    fun motionMatchesTokensJsonOvershootIncluded() {
        assertEquals(CubicBezierEasing(0.2f, 0f, 0f, 1.1f), MotionTokens.emphasized)
        val motion = tokens.group("motion")
        val easings =
            motion.filterValues { it.type() == "cubicBezier" }.mapValues { (_, token) ->
                val points = token.jsonObject.getValue("\$value").jsonArray.map { it.jsonPrimitive.float }
                CubicBezierEasing(points[0], points[1], points[2], points[3])
            }
        assertEquals(easings, MotionTokens.values())
        assertEquals(
            motion.filterValues { it.type() == "duration" }.mapValues { (_, token) -> token.value() },
            mapOf("fast" to "${MotionTokens.FAST_MILLIS}ms", "med" to "${MotionTokens.MED_MILLIS}ms") +
                ("slow" to "${MotionTokens.SLOW_MILLIS}ms")
        )
    }

    /** The names iOS gives these colours, so that both apps use the same one for the same thing. */
    @Test
    fun rolesUseTheColoursOfIos() {
        val byIosName = leaves("color").mapNotNull { (_, token) -> token.norviq("ios")?.let { it to token } }.toMap()
        val roles: Map<String, NorviqColors.() -> Color> =
            mapOf(
                "VigilTint" to { tint },
                "VigilTintSoft" to { tintSoft },
                "VigilSecondaryTint" to { tintSecondary },
                "OnTint" to { onTint },
                "VigilPageBackground" to { page },
                "VigilCardBackground" to { card },
                "VigilElevatedCard" to { cardElevated },
                "VigilTopBarBackground" to { topBar },
                "VigilForeground" to { text },
                "VigilSecondaryText" to { textSecondary },
                "VigilTertiaryText" to { textTertiary },
                "VigilSeparator" to { separator },
                "TertiaryFill" to { fillTertiary },
                "VigilGain" to { gain },
                "VigilLoss" to { loss },
                "VigilFlat" to { flat },
                "VigilInfo" to { info },
                "VigilWarning" to { warning }
            )
        assertEquals(byIosName.keys.filterNot { "Cadence" in it }.toSet(), roles.keys)
        roles.forEach { (name, role) ->
            val token = byIosName.getValue(name)
            assertEquals("$name, light", token.color(), LightColors.role())
            assertEquals("$name, dark", token.darkColor(), DarkColors.role())
        }
    }

    @Test
    fun androidOnlyRolesUseTheWebColours() {
        assertEquals(Color(0xFF80612A), LightColors.tint)
        assertEquals(Color(0xFFD8B477), DarkColors.tint)
        listOf(LightColors to ColorTokens.borderHairline.light, DarkColors to ColorTokens.borderHairline.dark)
            .forEach { (colors, hairline) -> assertEquals(hairline, colors.hairline) }
        assertEquals(Color(0xFF8E8676), LightColors.controlBorder)
        assertEquals(Color(0xFFA39E94), LightColors.textDisabled)
        assertEquals(Color(0x730A101A), LightColors.scrim)
    }

    @Test
    fun materialRolesHoldOnlyOurColours() {
        listOf(LightColors to DarkColors, DarkColors to LightColors).forEach { (colors, inverse) ->
            val ours = with(colors) {
                setOf(tint, onTint, page, card, cardElevated, topBar, text, textSecondary, separator) +
                    setOf(controlBorder, loss, scrim, tintSoft.compositeOver(card)) +
                    setOf(inverse.tint, inverse.card, inverse.text)
            }
            val material = colors.toMaterial(inverse)
            assertEquals(emptyMap<String, Color>(), material.colours().filterValues { it !in ours })
            assertEquals(colors.tint, material.primary)
            assertEquals(colors.onTint, material.onPrimary)
            assertEquals(colors.page, material.background)
            assertEquals(colors.card, material.surface)
            assertEquals(colors.cardElevated, material.surfaceContainerHigh)
            assertEquals(colors.loss, material.error)
            assertEquals(colors.separator, material.outlineVariant)
        }
    }

    @Test
    fun spacingAndShapes() {
        with(Spacing()) {
            assertEquals(listOf(4.dp, 8.dp, 12.dp, 16.dp, 24.dp, 32.dp), listOf(xs, sm, md, lg, xl, xxl))
        }
        with(NorviqShapes()) {
            val radii = listOf(small, control, card, hero).map { it.topStart.toString() }
            assertEquals(listOf(8, 12, 16, 20).map { "CornerSize(size = $it.0.dp)" }, radii)
        }
    }

    @Test
    fun typeScale() {
        with(NorviqTypography()) {
            assertEquals(
                listOf(40, 32, 24, 20, 16, 15, 13, 12, 11).map { it.sp },
                listOf(display, title1, title2, title3, body, subhead, footnote, caption, caption2).map { it.fontSize }
            )
            assertEquals(
                listOf(44, 38, 28, 24, 22, 20, 18, 16, 14).map { it.sp },
                listOf(display, title1, title2, title3, body, subhead, footnote, caption, caption2).map {
                    it.lineHeight
                }
            )
            assertEquals(FontFamily.Monospace, overline.fontFamily)
            assertEquals(FontWeight.Bold, overline.fontWeight)
            assertEquals(1.2.sp, overline.letterSpacing)
            assertEquals(11.sp, overline.fontSize)
        }
    }

    @Test
    fun onlyPageTitlesUseTheDisplayFace() {
        with(NorviqTypography()) {
            assertEquals(title1.fontSize, pageTitle.fontSize)
            assertTrue(pageTitle.fontFamily != FontFamily.SansSerif)
            val others =
                listOf(display, title1, title2, title3, body, subhead, footnote, caption, caption2) +
                    listOf(displayNumber, metricNumber, numeric)
            assertEquals(setOf(FontFamily.SansSerif), others.map { it.fontFamily }.toSet())
            listOf(displayNumber, metricNumber, numeric).forEach { assertEquals("tnum", it.fontFeatureSettings) }
        }
    }

    /** At least 4.5:1, WCAG AA for text. */
    @Test
    fun textIsReadable() {
        val pairs =
            listOf(LightColors, DarkColors).flatMap { colors ->
                val theme = if (colors == LightColors) "light" else "dark"
                val inks =
                    with(colors) {
                        mapOf(
                            "text" to text,
                            "textSecondary" to textSecondary,
                            "textTertiary" to textTertiary,
                            "tint" to tint,
                            "gain" to gain,
                            "loss" to loss,
                            "flat" to flat,
                            "info" to info,
                            "warning" to warning
                        )
                    }
                val surfaces =
                    with(colors) {
                        mapOf(
                            "page" to page,
                            "card" to card,
                            "cardElevated" to cardElevated,
                            "fillTertiary on card" to fillTertiary.compositeOver(card)
                        )
                    }
                inks.flatMap { (ink, inkColor) ->
                    surfaces.map { (surface, color) -> "$theme $ink on $surface" to contrast(inkColor, color) }
                } + ("$theme onTint on tint" to contrast(colors.onTint, colors.tint))
            }
        assertEquals(74, pairs.size)
        val low = pairs.filter { (_, ratio) ->
            ratio < 4.5
        }.map { (pair, ratio) -> "$pair %.2f".format(Locale.ROOT, ratio) }
        // iOS's values, kept. Only the first is in use: the caption of a MetricTile.
        assertEquals(
            listOf(
                "dark textTertiary on cardElevated 4.18",
                "dark textTertiary on fillTertiary on card 3.97",
                "dark loss on fillTertiary on card 4.38"
            ),
            low
        )
    }

    /** WCAG 2 contrast. */
    private fun contrast(ink: Color, surface: Color): Double {
        val (dark, light) = listOf(ink.luminance(), surface.luminance()).sorted()
        return (light + 0.05) / (dark + 0.05)
    }

    private fun leaves(group: String): List<Pair<List<String>, JsonObject>> {
        fun walk(node: JsonObject, path: List<String>): List<Pair<List<String>, JsonObject>> =
            node.entries.filterNot { it.key.startsWith("$") }.flatMap { (key, child) ->
                val token = child.jsonObject
                if ("\$value" in token) listOf((path + key) to token) else walk(token, path + key)
            }
        return walk(tokens.getValue(group).jsonObject, emptyList())
    }

    private fun List<String>.kotlinName() = first() + drop(1).joinToString("") { it.replaceFirstChar(Char::uppercase) }

    private fun JsonObject.group(name: String) = getValue(name).jsonObject.filterKeys { !it.startsWith("$") }

    private fun JsonElement.value() = jsonObject.getValue("\$value").jsonPrimitive.content

    private fun JsonElement.type() = jsonObject["\$type"]?.jsonPrimitive?.content

    private fun JsonElement.norviq(key: String) =
        jsonObject.getValue("\$extensions").jsonObject.getValue("norviq").jsonObject[key]?.jsonPrimitive?.content

    private fun JsonElement.color() = parse(value())

    private fun JsonElement.darkColor() = parse(checkNotNull(norviq("dark")))

    /** By channel, not the way the generator does it: `#RRGGBB(AA)`. */
    private fun parse(hex: String): Color {
        val (red, green, blue) = hex.drop(1).chunked(2).map { it.toInt(16) }
        return Color(red, green, blue, alpha = hex.drop(7).ifEmpty { "FF" }.toInt(16))
    }

    private fun dimensions(group: String, name: (String) -> String): Map<String, String> =
        tokens.group(group).entries.associate { (key, token) -> name(key) to token.value() }

    private fun Any.dps() = values().mapValues { (_, value) -> "${Dp(value as Float).value.toInt()}px" }

    /** The properties of a token object by name. A Dp is a Float to Java. */
    private fun Any.values(): Map<String, Any?> = javaClass.declaredFields
        // Kotlin and Compose add fields of their own.
        .filter { it.name !in setOf("INSTANCE", "\$stable") && !it.name.endsWith("_MILLIS") }
        .associate { field ->
            field.isAccessible = true
            field.name to field.get(this)
        }

    /** Every colour of Material's scheme. A Color is a Long to Java. */
    private fun Any.colours(): Map<String, Color> = javaClass.declaredFields
        .filter { it.type == Long::class.javaPrimitiveType }
        .onEach { it.isAccessible = true }
        .associate { it.name to Color(it.getLong(this).toULong()) }
        .also { assertTrue("found ${it.size}", it.size >= 48) }
}
