package org.norviq.core.model

import kotlinx.serialization.KSerializer
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import kotlinx.serialization.descriptors.elementNames
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject

@Serializable
data class ApiEnvelope<T>(val data: T? = null, val message: String? = null)

/**
 * Decodes a response [body] that is either the value itself or `{"data": value}`.
 *
 * The envelope wins when the body has a `data` key and the target has no field of that name. Trying
 * the bare shape first is not safe: a type whose fields all have defaults decodes an envelope into
 * an empty object, because unknown keys are ignored. Without a `data` key the body is always the
 * value: the server leaves empty optionals out, so `{}` can be a whole response.
 *
 * @throws SerializationException if [body] is not JSON or fits neither shape.
 */
@Suppress("TooGenericExceptionCaught")
fun <T> Json.decodeBareOrEnvelope(serializer: KSerializer<T>, body: String): T {
    val payload = payloadFor(serializer, parseToJsonElement(body))
    return try {
        decodeFromJsonElement(serializer, payload)
    } catch (e: IndexOutOfBoundsException) {
        // kotlinx throws this one for an object or array where the target is a single primitive.
        throw SerializationException("Not a single value for ${serializer.descriptor.serialName}", e)
    }
}

private fun payloadFor(serializer: KSerializer<*>, root: JsonElement): JsonElement {
    val descriptor = serializer.descriptor
    val data = (root as? JsonObject)?.takeUnless { "data" in descriptor.elementNames }?.get("data")
    if (data is JsonNull) throw SerializationException("No data in the response for ${descriptor.serialName}")
    return data ?: root
}
