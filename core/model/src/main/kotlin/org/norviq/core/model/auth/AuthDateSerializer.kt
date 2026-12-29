// encodeNull is the only way for a serializer to write its own null.
@file:OptIn(ExperimentalSerializationApi::class)

package org.norviq.core.model.auth

import java.math.BigDecimal
import java.time.DateTimeException
import java.time.Instant
import java.time.OffsetDateTime
import java.time.format.DateTimeFormatter
import java.time.format.ResolverStyle
import java.util.Locale
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.KSerializer
import kotlinx.serialization.descriptors.PrimitiveKind
import kotlinx.serialization.descriptors.PrimitiveSerialDescriptor
import kotlinx.serialization.descriptors.SerialDescriptor
import kotlinx.serialization.descriptors.nullable
import kotlinx.serialization.encoding.Decoder
import kotlinx.serialization.encoding.Encoder
import kotlinx.serialization.json.JsonDecoder
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonPrimitive
import org.norviq.core.model.serializers.APPLE_REFERENCE_EPOCH_SECOND
import org.norviq.core.model.serializers.LenientInstantSerializer
import org.norviq.core.model.serializers.instantAt
import org.norviq.core.model.serializers.isoInstant
import org.norviq.core.model.serializers.secondsIn

/** A number this far from zero counts from 1970, a smaller one from 2001 (`AuthHTTPClient.swift`). */
private val FIRST_UNIX_SECONDS = BigDecimal("1000000000")

/**
 * `2006-01-01 00:00:00 +0000`, as a database writes it. Strict, or 30 February would be read as 28 February; a strict
 * `yyyy` needs an era, hence `uuuu`.
 */
private val DATABASE = DateTimeFormatter.ofPattern("uuuu-MM-dd HH:mm:ss Z", Locale.ROOT)
    .withResolverStyle(ResolverStyle.STRICT)

/**
 * The date of birth in the answer to a sign-in, in every form that iOS reads. What cannot be read is null and never
 * a failure, for no sign-in depends on this date. Writes as [LenientInstantSerializer] does.
 */
object AuthDateSerializer : KSerializer<Instant?> {
    override val descriptor: SerialDescriptor =
        PrimitiveSerialDescriptor("org.norviq.AuthDate", PrimitiveKind.STRING).nullable

    override fun deserialize(decoder: Decoder): Instant? {
        val element = (decoder as JsonDecoder).decodeJsonElement()
        if (element !is JsonPrimitive || element is JsonNull) return null
        return try {
            if (element.isString) fromText(element.content) else fromNumber(element.content)
        } catch (_: DateTimeException) {
            null
        }
    }

    override fun serialize(encoder: Encoder, value: Instant?) {
        if (value == null) encoder.encodeNull() else LenientInstantSerializer.serialize(encoder, value)
    }

    private fun fromText(text: String): Instant? = isoInstant(text)
        ?: fromNumber(text)
        ?: OffsetDateTime.parse(text, DATABASE).toInstant()

    private fun fromNumber(text: String): Instant? = secondsIn(text)?.let {
        instantAt(it, if (it.abs() >= FIRST_UNIX_SECONDS) 0 else APPLE_REFERENCE_EPOCH_SECOND)
    }
}
