package org.norviq.core.common.format

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.double
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.norviq.core.common.AppLanguage

/** One row of a money fixture file: what every platform must print for a value. */
class MoneyFixture private constructor(row: JsonObject) {
    private val kind = row.text("kind")
    private val style = row.text("style")
    private val value = row.getValue("value").jsonPrimitive.double
    private val currency = row["currency"]?.jsonPrimitive?.contentOrNull
    private val locale = row.text("locale")
    private val expected = row.text("expected")

    /** What the formatter printed instead, or null if it was right. */
    fun mismatch(): String? {
        val actual = format()
        return "$kind/$style $value $currency $locale: got ${actual.visible()}, expected ${expected.visible()}"
            .takeIf { actual != expected }
    }

    private fun format(): String {
        val language =
            when (locale) {
                "en-US" -> AppLanguage.ENGLISH
                "pt-PT" -> AppLanguage.PORTUGUESE_PT
                else -> error("no app language for $locale")
            }
        return when ("$kind/$style") {
            "money/standard" -> MoneyFormatter.format(value, currency, language)
            "money/signed" -> MoneyFormatter.signed(value, currency, language)
            "percent/signed1" -> MoneyFormatter.percentSigned(value, language)
            else -> error("no formatter for $kind/$style")
        }
    }

    companion object {
        /** The rows of the fixture shared with web and iOS that Android has to pass. */
        fun shared(): List<MoneyFixture> = rows("money.json")
            .filter { row -> row.getValue("platforms").jsonArray.any { it.jsonPrimitive.content == "android" } }
            .map(::MoneyFixture)

        /** Edge cases, as the iOS formatter prints them. */
        fun fromIos(): List<MoneyFixture> = rows("money-android.json").map(::MoneyFixture)

        private fun rows(file: String): List<JsonObject> {
            val stream =
                checkNotNull(MoneyFixture::class.java.getResourceAsStream("/format/$file")) { "$file is missing" }
            val text = stream.use { it.readBytes().decodeToString() }
            return Json.parseToJsonElement(text).jsonObject.getValue("cases").jsonArray.map { it.jsonObject }
        }

        private fun JsonObject.text(key: String): String = getValue(key).jsonPrimitive.content

        /** Spells out every character that is not ASCII, so a wrong space or minus shows in a failure. */
        private fun String.visible(): String =
            map { if (it.code < 0x80) "$it" else "<%04X>".format(it.code) }.joinToString("")
    }
}
