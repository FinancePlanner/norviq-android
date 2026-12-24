package org.norviq.core.model

import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.intOrNull

private const val UNAUTHORIZED = 401
private const val FORBIDDEN = 403
private const val MAX_PLAIN_MESSAGE = 200

/**
 * Reads a failed response. It never throws: a [body] it cannot read gives the status as the message.
 *
 * Handles the standard envelope (`reason`), the billing body (`error`, with the plan fields) and
 * short plain text. A 401 is [ApiError.Unauthorized] whatever the body is.
 */
fun parseApiError(status: Int, body: String?): ApiError {
    val text = body.orEmpty().trim()
    val json = jsonObjectOrNull(text)
    val message = json?.serverMessage() ?: text.takeIf { it.isPlainMessage() } ?: "HTTP $status"
    val code = json?.string("code")
    return when {
        status == UNAUTHORIZED -> ApiError.Unauthorized(message)
        code == "upgrade_required" -> upgradeRequired(message, json)
        status == FORBIDDEN && json?.string("reason") == "AI_CONSENT_REQUIRED" -> ApiError.AiConsentRequired(message)
        else -> ApiError.Http(status, code, message, json?.string("requestId"), json?.details().orEmpty())
    }
}

private fun upgradeRequired(message: String, json: JsonObject) = ApiError.UpgradeRequired(
    message = message,
    feature = json.string("feature"),
    plan = json.string("plan"),
    requiredPlan = json.string("requiredPlan"),
    limit = json.int("limit"),
    current = json.int("current")
)

private fun jsonObjectOrNull(text: String): JsonObject? = if (text.startsWith("{")) {
    try {
        NorviqJson.parseToJsonElement(text) as? JsonObject
    } catch (_: SerializationException) {
        null
    }
} else {
    null
}

/** Short one-line text that is not HTML, and not JSON of a shape we do not read. */
private fun String.isPlainMessage(): Boolean = isNotEmpty() &&
    length <= MAX_PLAIN_MESSAGE &&
    none { it == '\n' || it == '\r' } &&
    first() !in "<{[\"" &&
    this != "null" &&
    toBooleanStrictOrNull() == null &&
    toDoubleOrNull() == null

private fun JsonObject.serverMessage(): String? {
    val data = this["data"] as? JsonObject
    return string("reason")
        ?: string("error")
        ?: data?.string("error")
        ?: data?.string("message")
        ?: string("message")
        ?: string("detail")
}

private fun JsonObject.string(key: String): String? =
    (this[key] as? JsonPrimitive)?.takeIf { it.isString && it.content.isNotBlank() }?.content

private fun JsonObject.int(key: String): Int? = (this[key] as? JsonPrimitive)?.takeUnless { it.isString }?.intOrNull

private fun JsonObject.details(): Map<String, String> {
    val details = this["details"] as? JsonObject ?: return emptyMap()
    return details.keys.mapNotNull { key -> details.string(key)?.let { key to it } }.toMap()
}
