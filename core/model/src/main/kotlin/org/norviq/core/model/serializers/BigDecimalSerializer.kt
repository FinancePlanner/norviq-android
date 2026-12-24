// JsonUnquotedLiteral is the only way to write a number with all its digits.
@file:OptIn(ExperimentalSerializationApi::class)

package org.norviq.core.model.serializers

import java.math.BigDecimal
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.KSerializer
import kotlinx.serialization.SerializationException
import kotlinx.serialization.descriptors.PrimitiveKind
import kotlinx.serialization.descriptors.PrimitiveSerialDescriptor
import kotlinx.serialization.descriptors.SerialDescriptor
import kotlinx.serialization.encoding.Decoder
import kotlinx.serialization.encoding.Encoder
import kotlinx.serialization.json.JsonEncoder
import kotlinx.serialization.json.JsonUnquotedLiteral

// Far beyond any amount; "1e999999999" would otherwise be written out as a gigabyte of zeros.
private const val MAX_SCALE = 1000

/**
 * Money and quantities. Reads a number or a numeric string from its own digits, never through a
 * Double, keeping the scale. Writes a JSON number without an exponent.
 */
object BigDecimalSerializer : KSerializer<BigDecimal> {
    override val descriptor: SerialDescriptor =
        PrimitiveSerialDescriptor("org.norviq.BigDecimal", PrimitiveKind.DOUBLE)

    override fun deserialize(decoder: Decoder): BigDecimal =
        decoder.decodeScalar("a number").content.toBigDecimalOrNull()?.takeIf { it.scale() in -MAX_SCALE..MAX_SCALE }
            ?: throw SerializationException("Not a number")

    override fun serialize(encoder: Encoder, value: BigDecimal) {
        (encoder as JsonEncoder).encodeJsonElement(JsonUnquotedLiteral(value.toPlainString()))
    }
}
