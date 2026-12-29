package org.norviq.core.model.serializers

import kotlinx.serialization.SerializationException
import kotlinx.serialization.encoding.Decoder
import kotlinx.serialization.json.JsonDecoder
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonPrimitive

/** The string, number or boolean at this position, with its text exactly as sent. */
internal fun Decoder.decodeScalar(type: String): JsonPrimitive {
    val element = (this as JsonDecoder).decodeJsonElement()
    if (element !is JsonPrimitive || element is JsonNull) throw SerializationException("Expected $type")
    return element
}
