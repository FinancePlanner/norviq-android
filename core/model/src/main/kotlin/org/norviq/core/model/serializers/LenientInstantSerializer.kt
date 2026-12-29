package org.norviq.core.model.serializers

import java.math.BigDecimal
import java.math.RoundingMode
import java.time.DateTimeException
import java.time.Instant
import java.time.LocalDate
import java.time.OffsetDateTime
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit
import kotlinx.serialization.KSerializer
import kotlinx.serialization.SerializationException
import kotlinx.serialization.descriptors.PrimitiveKind
import kotlinx.serialization.descriptors.PrimitiveSerialDescriptor
import kotlinx.serialization.descriptors.SerialDescriptor
import kotlinx.serialization.encoding.Decoder
import kotlinx.serialization.encoding.Encoder

/** 2001-01-01T00:00:00Z, the zero of Apple's `timeIntervalSinceReferenceDate`. */
internal const val APPLE_REFERENCE_EPOCH_SECOND = 978_307_200L
private const val NANO_DIGITS = 9

// Far beyond any real date, and small enough that the arithmetic below cannot blow up.
private const val MAX_SECONDS_SCALE = 100
private val MAX_SECONDS = BigDecimal("1E11")

private val DATE_TIME = Regex("""\d{4}-\d{2}-\d{2}T\d{2}:\d{2}:\d{2}(\.\d{1,9})?(Z|[+-]\d{2}:\d{2})""")
private val DATE = Regex("""\d{4}-\d{2}-\d{2}""")

/**
 * Reads every date the API and the iOS client accept: ISO 8601 with `Z` or an offset, a bare
 * `yyyy-MM-dd` (UTC midnight), or seconds since 2001 as a number or a numeric string. Writes ISO
 * 8601 in UTC at second precision, as the server does.
 *
 * A number is always seconds since 2001-01-01, never since 1970. Some fields send Unix seconds,
 * such as the quote `timestamp`; this serializer would read those 31 years late without an error,
 * so they need their own serializer.
 */
object LenientInstantSerializer : KSerializer<Instant> {
    override val descriptor: SerialDescriptor =
        PrimitiveSerialDescriptor("org.norviq.LenientInstant", PrimitiveKind.STRING)

    override fun deserialize(decoder: Decoder): Instant {
        val scalar = decoder.decodeScalar("a date")
        val text = scalar.content
        return try {
            val iso = if (scalar.isString) isoInstant(text) else null
            iso ?: instantAt(
                secondsIn(text) ?: throw SerializationException("Not an ISO 8601 date or seconds since 2001"),
                APPLE_REFERENCE_EPOCH_SECOND
            )
        } catch (e: DateTimeException) {
            throw SerializationException("Not a date", e)
        }
    }

    override fun serialize(encoder: Encoder, value: Instant) {
        encoder.encodeString(DateTimeFormatter.ISO_INSTANT.format(value.truncatedTo(ChronoUnit.SECONDS)))
    }
}

/**
 * [text] as ISO 8601 with `Z` or an offset, or as a bare `yyyy-MM-dd` (UTC midnight); null if it has neither form.
 *
 * @throws DateTimeException if it has the form and is no date.
 */
internal fun isoInstant(text: String): Instant? = when {
    // Not Instant.parse: older Android runtimes reject an offset there.
    DATE_TIME.matches(text) -> OffsetDateTime.parse(text, DateTimeFormatter.ISO_OFFSET_DATE_TIME).toInstant()

    DATE.matches(text) -> LocalDate.parse(text).atStartOfDay().toInstant(ZoneOffset.UTC)

    else -> null
}

/** [text] as a count of seconds; null if it is no number, or far beyond any date. */
internal fun secondsIn(text: String): BigDecimal? = text.toBigDecimalOrNull()
    ?.takeIf { it.scale() in -MAX_SECONDS_SCALE..MAX_SECONDS_SCALE && it.abs() < MAX_SECONDS }

/** The instant [seconds] after the one that is [epochSecond] seconds after 1970. */
internal fun instantAt(seconds: BigDecimal, epochSecond: Long): Instant {
    val whole = seconds.setScale(0, RoundingMode.FLOOR)
    val nanos = seconds.subtract(whole).movePointRight(NANO_DIGITS).toLong()
    return Instant.ofEpochSecond(epochSecond + whole.toLong(), nanos)
}
