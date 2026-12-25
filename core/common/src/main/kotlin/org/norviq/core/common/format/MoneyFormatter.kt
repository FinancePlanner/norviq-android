package org.norviq.core.common.format

import java.math.BigDecimal
import java.math.RoundingMode
import java.util.Currency
import java.util.Locale
import org.norviq.core.common.AppLanguage

private const val NBSP = "\u00A0"
private const val MINUS = "\u2212"
private const val DASH = "\u2014"
private const val DEFAULT_DECIMALS = 2
private const val PERCENT_DECIMALS = 1
private const val GROUP_SIZE = 3

/**
 * The one way to print money and percentages, the same on every device and as on iOS.
 *
 * `java.text` and ICU group, round and place signs differently from one Android version to the next, so all of
 * that is decided here. The platform only says what a currency's symbol is and how many decimals it has.
 *
 * The currency comes from the data. Without one the number is followed by a dash, never by a guessed symbol.
 */
object MoneyFormatter {
    /** What stands for a number that is not there. */
    const val UNAVAILABLE = DASH

    /** "€124,580.42", "48 432,05 US$", "−€5.00". */
    fun format(value: Double?, currencyCode: String?, language: AppLanguage): String =
        money(value, currencyCode, language, plus = "")

    /** A change: "+€13,480.10", "−168,78 US$", and no sign when it rounds to zero. */
    fun signed(value: Double?, currencyCode: String?, language: AppLanguage): String =
        money(value, currencyCode, language, plus = "+")

    /** A fraction as a signed percentage with one decimal: 0.0321 is "+3.2%". */
    fun percentSigned(fraction: Double?, language: AppLanguage): String =
        percent(fraction, language)?.signed ?: UNAVAILABLE

    /** The same percentage with what a component needs to draw and speak it; null when there is no number. */
    fun percent(fraction: Double?, language: AppLanguage): PercentText? {
        if (fraction == null || !fraction.isFinite()) return null
        // Not `fraction * 100`: that is a new Double, which can round the other way.
        val rounded = BigDecimal.valueOf(fraction).movePointRight(2).setScale(PERCENT_DECIMALS, RoundingMode.HALF_EVEN)
        val unsigned = NumberStyle.of(language).number(rounded) + "%"
        return PercentText(rounded.signText(plus = "+") + unsigned, unsigned, rounded.signum())
    }

    private fun money(value: Double?, currencyCode: String?, language: AppLanguage, plus: String): String {
        if (value == null || !value.isFinite()) return UNAVAILABLE
        val style = NumberStyle.of(language)
        val code = currencyCode?.trim()?.uppercase()?.ifEmpty { null }
        val currency = code?.let(::currencyOrNull)
        val decimals = currency?.defaultFractionDigits?.takeIf { it >= 0 } ?: DEFAULT_DECIMALS
        val rounded = BigDecimal.valueOf(value).setScale(decimals, RoundingMode.HALF_EVEN)
        val number = style.number(rounded)
        val amount = if (code ==
            null
        ) {
            number + NBSP + DASH
        } else {
            style.place(currency?.getSymbol(style.locale) ?: code, number)
        }
        return rounded.signText(plus) + amount
    }

    /** Null for a code that is no ISO currency, such as BTC. */
    private fun currencyOrNull(code: String): Currency? = try {
        Currency.getInstance(code)
    } catch (_: IllegalArgumentException) {
        null
    }

    /** Taken from the rounded number, so nothing prints as minus zero. */
    private fun BigDecimal.signText(plus: String): String = when (signum()) {
        1 -> plus
        -1 -> MINUS
        else -> ""
    }
}

/** A percentage as shown ([signed]) and as spoken ([unsigned]); [sign] is that of the rounded number: -1, 0 or 1. */
class PercentText internal constructor(val signed: String, val unsigned: String, val sign: Int)

private enum class NumberStyle(
    val locale: Locale,
    private val decimalMark: String,
    private val groupMark: String,
    /** Fewer digits than this before the decimal mark are not grouped. */
    private val groupsFrom: Int,
    private val symbolFirst: Boolean
) {
    ENGLISH(Locale.US, ".", ",", groupsFrom = 4, symbolFirst = true),
    PORTUGUESE(Locale.forLanguageTag("pt-PT"), ",", NBSP, groupsFrom = 5, symbolFirst = false);

    /** The digits of [value], without its sign. */
    fun number(value: BigDecimal): String {
        val digits = value.abs().toPlainString()
        val whole = digits.substringBefore('.')
        val decimals = digits.substringAfter('.', missingDelimiterValue = "")
        val grouped =
            if (whole.length < groupsFrom) {
                whole
            } else {
                whole.reversed().chunked(GROUP_SIZE).joinToString(groupMark).reversed()
            }
        return if (decimals.isEmpty()) grouped else grouped + decimalMark + decimals
    }

    fun place(symbol: String, number: String): String = when {
        !symbolFirst -> number + NBSP + symbol

        // "$1", but "CHF 1".
        symbol.last().isLetterOrDigit() -> symbol + NBSP + number

        else -> symbol + number
    }

    companion object {
        fun of(language: AppLanguage): NumberStyle = when (language) {
            AppLanguage.ENGLISH -> ENGLISH
            AppLanguage.PORTUGUESE_PT -> PORTUGUESE
        }
    }
}
