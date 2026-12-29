package org.norviq.core.model.serializers

import kotlinx.serialization.KSerializer
import kotlinx.serialization.SerializationException
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.descriptors.SerialDescriptor
import kotlinx.serialization.encoding.Decoder
import kotlinx.serialization.encoding.Encoder
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonDecoder

/**
 * A list that leaves out the rows it cannot read, such as one of a kind that this build does not know. For lists of
 * objects. What is no list at all still fails.
 */
class LenientListSerializer<T>(private val row: KSerializer<T>) : KSerializer<List<T>> {
    override val descriptor: SerialDescriptor = ListSerializer(row).descriptor

    override fun deserialize(decoder: Decoder): List<T> {
        val input = decoder as JsonDecoder
        val rows = input.decodeJsonElement() as? JsonArray ?: throw SerializationException("Expected a list")
        return rows.mapNotNull {
            try {
                input.json.decodeFromJsonElement(row, it)
            } catch (_: SerializationException) {
                null
            }
        }
    }

    override fun serialize(encoder: Encoder, value: List<T>) {
        encoder.encodeSerializableValue(ListSerializer(row), value)
    }
}
