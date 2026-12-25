package org.norviq.core.common.format

import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset
import java.time.temporal.ChronoUnit
import org.norviq.core.common.AppLanguage

/**
 * When a series is too old to carry a change, and how its date reads.
 *
 * One rule for every screen: a last point more than [STALE_AFTER_DAYS] calendar days old hides the change, and
 * "Prices as of" its date stands there instead.
 */
object AsOf {
    private const val STALE_AFTER_DAYS = 4L
    private val ENGLISH_MONTHS =
        listOf("Jan", "Feb", "Mar", "Apr", "May", "Jun", "Jul", "Aug", "Sep", "Oct", "Nov", "Dec")
    private val PORTUGUESE_MONTHS =
        listOf("jan.", "fev.", "mar.", "abr.", "mai.", "jun.", "jul.", "ago.", "set.", "out.", "nov.", "dez.")

    fun isStale(last: LocalDate, today: LocalDate): Boolean = ChronoUnit.DAYS.between(last, today) > STALE_AFTER_DAYS

    /** Today for [isStale]: the API dates its series in UTC. */
    fun utcDay(now: Instant): LocalDate = now.atZone(ZoneOffset.UTC).toLocalDate()

    /** "11 Nov 2026", "11 nov. 2026". The names are our own, because Android's change between versions. */
    fun label(date: LocalDate, language: AppLanguage): String {
        val months =
            when (language) {
                AppLanguage.ENGLISH -> ENGLISH_MONTHS
                AppLanguage.PORTUGUESE_PT -> PORTUGUESE_MONTHS
            }
        return "${date.dayOfMonth} ${months[date.monthValue - 1]} ${date.year}"
    }
}
