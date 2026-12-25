package org.norviq.core.common.format

import java.time.Instant
import java.time.LocalDate
import java.util.TimeZone
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.norviq.core.common.AppLanguage
import org.norviq.core.common.AppLanguage.ENGLISH
import org.norviq.core.common.AppLanguage.PORTUGUESE_PT

class AsOfTest {
    private val today = LocalDate.parse("2027-01-02")

    @Test
    fun isStaleAfterFourCalendarDays() {
        assertFalse(AsOf.isStale(today, today))
        assertFalse(AsOf.isStale(today.minusDays(4), today))
        assertTrue(AsOf.isStale(today.minusDays(5), today))
        assertTrue(AsOf.isStale(today.minusYears(1), today))
        assertFalse(AsOf.isStale(today.plusDays(9), today))
    }

    @Test
    fun readsNowAsAUtcDayInAnyTimeZone() {
        val before = TimeZone.getDefault()
        try {
            listOf("Pacific/Honolulu", "Asia/Tokyo").forEach { zone ->
                TimeZone.setDefault(TimeZone.getTimeZone(zone))
                assertEquals(LocalDate.parse("2026-11-11"), AsOf.utcDay(Instant.parse("2026-11-11T00:00:00Z")))
                assertEquals(LocalDate.parse("2026-11-11"), AsOf.utcDay(Instant.parse("2026-11-11T23:59:59Z")))
            }
        } finally {
            TimeZone.setDefault(before)
        }
    }

    @Test
    fun namesEveryMonth() {
        assertEquals(
            "Jan Feb Mar Apr May Jun Jul Aug Sep Oct Nov Dec".split(" ").map { "9 $it 2026" },
            labels(ENGLISH)
        )
        assertEquals(
            "jan. fev. mar. abr. mai. jun. jul. ago. set. out. nov. dez.".split(" ").map { "9 $it 2026" },
            labels(PORTUGUESE_PT)
        )
    }

    private fun labels(language: AppLanguage) = (1..12).map { AsOf.label(LocalDate.of(2026, it, 9), language) }
}
