package org.norviq.core.model.serializers

import java.util.UUID
import kotlinx.serialization.KSerializer
import kotlinx.serialization.SerializationException
import kotlinx.serialization.descriptors.PrimitiveKind
import kotlinx.serialization.descriptors.PrimitiveSerialDescriptor
import kotlinx.serialization.descriptors.SerialDescriptor
import kotlinx.serialization.encoding.Decoder
import kotlinx.serialization.encoding.Encoder

// UUID.fromString also takes shortened groups such as "1-2-3-4-5".
private val CANONICAL = Regex("[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}")

/** Reads a UUID in either case and writes it uppercase, as the server and iOS do. */
object UppercaseUuidSerializer : KSerializer<UUID> {
    override val descriptor: SerialDescriptor =
        PrimitiveSerialDescriptor("org.norviq.UppercaseUuid", PrimitiveKind.STRING)

    override fun deserialize(decoder: Decoder): UUID {
        val scalar = decoder.decodeScalar("a UUID")
        if (!scalar.isString || !CANONICAL.matches(scalar.content)) throw SerializationException("Not a UUID")
        return UUID.fromString(scalar.content)
    }

    override fun serialize(encoder: Encoder, value: UUID) {
        encoder.encodeString(value.toString().uppercase())
    }
}
