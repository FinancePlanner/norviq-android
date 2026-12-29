package org.norviq.core.common.format

import java.util.Locale
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.norviq.core.common.AppLanguage
import org.norviq.core.common.AppLanguage.ENGLISH
import org.norviq.core.common.AppLanguage.PORTUGUESE_PT

class MoneyFormatterTest {
    @Test
    fun sharedFixture() = assertAllPass(rows = 20, MoneyFixture.shared())

    @Test
    fun iosFixture() = assertAllPass(rows = 64, MoneyFixture.fromIos())

    private fun assertAllPass(rows: Int, fixtures: List<MoneyFixture>) {
        assertEquals(rows, fixtures.size)
        assertEquals(emptyList<String>(), fixtures.mapNotNull { it.mismatch() })
    }

    @Test
    fun valueThatIsNotANumberIsADash() {
        listOf(null, Double.NaN, Double.POSITIVE_INFINITY, Double.NEGATIVE_INFINITY).forEach { value ->
            AppLanguage.entries.forEach { language ->
                assertEquals("—", MoneyFormatter.format(value, "EUR", language))
                assertEquals("—", MoneyFormatter.signed(value, null, language))
                assertEquals("—", MoneyFormatter.percentSigned(value, language))
                assertNull(MoneyFormatter.percent(value, language))
            }
        }
    }

    @Test
    fun blankCurrencyIsAMissingOne() {
        listOf(null, "", "  ").forEach { code ->
            assertEquals("48\u00A0432,05\u00A0—", MoneyFormatter.format(48432.05, code, PORTUGUESE_PT))
            assertEquals("−5.00\u00A0—", MoneyFormatter.signed(-5.0, code, ENGLISH))
            assertEquals("+5.00\u00A0—", MoneyFormatter.signed(5.0, code, ENGLISH))
        }
    }

    @Test
    fun codeIsTrimmedAndUppercased() {
        assertEquals("€1.00", MoneyFormatter.format(1.0, " eur\n", ENGLISH))
        assertEquals("BTC\u00A01.00", MoneyFormatter.format(1.0, "btc", ENGLISH))
    }

    @Test
    fun codeThatIsNoCurrencyIsItsOwnSymbolWithTwoDecimals() {
        listOf("BTC", "USDT", "X", "€").forEach { code ->
            assertEquals("1234,50\u00A0$code", MoneyFormatter.format(1234.5, code, PORTUGUESE_PT))
        }
        assertEquals("−USDT\u00A01,234.50", MoneyFormatter.format(-1234.5, "USDT", ENGLISH))
    }

    /** Java knows gold (XAU) as a currency with "-1" decimals. */
    @Test
    fun currencyWithoutAMinorUnitHasTwoDecimals() {
        assertEquals("XAU\u00A01.50", MoneyFormatter.format(1.5, "XAU", ENGLISH))
    }

    @Test
    fun groupsEveryThreeDigits() {
        assertEquals("€999.00", MoneyFormatter.format(999.0, "EUR", ENGLISH))
        assertEquals("€12,345,678,901.00", MoneyFormatter.format(12345678901.0, "EUR", ENGLISH))
        assertEquals("9999,99\u00A0€", MoneyFormatter.format(9999.99, "EUR", PORTUGUESE_PT))
        assertEquals(
            "12\u00A0345\u00A0678\u00A0901,00\u00A0€",
            MoneyFormatter.format(12345678901.0, "EUR", PORTUGUESE_PT)
        )
        assertEquals("+12\u00A0345,0%", MoneyFormatter.percentSigned(123.45, PORTUGUESE_PT))
    }

    /** `0.0055 * 100` is 0.5499999999999999 and `0.0085 * 100` is 0.8500000000000001: 0.5 % and 0.9 %. */
    @Test
    fun percentMovesTheDecimalPoint() {
        assertEquals("+0.6%", MoneyFormatter.percentSigned(0.0055, ENGLISH))
        assertEquals("+0.8%", MoneyFormatter.percentSigned(0.0085, ENGLISH))
    }

    @Test
    fun percentKeepsTextAndSignTogether() {
        val up = MoneyFormatter.percent(0.0321, ENGLISH)
        assertEquals(listOf("+3.2%", "3.2%", 1), listOf(up?.signed, up?.unsigned, up?.sign))
        val down = MoneyFormatter.percent(-0.0291, PORTUGUESE_PT)
        assertEquals(listOf("−2,9%", "2,9%", -1), listOf(down?.signed, down?.unsigned, down?.sign))
        listOf(0.0, -0.0, 0.0004, -0.0004, 0.0005, -0.0005).forEach {
            val flat = MoneyFormatter.percent(it, ENGLISH)
            assertEquals(listOf("0.0%", "0.0%", 0), listOf(flat?.signed, flat?.unsigned, flat?.sign))
        }
    }

    @Test
    fun doesNotReadTheDefaultLocale() {
        val before = Locale.getDefault()
        try {
            Locale.setDefault(Locale.forLanguageTag("ar-EG-u-nu-arab"))
            iosFixture()
            sharedFixture()
        } finally {
            Locale.setDefault(before)
        }
    }
}
