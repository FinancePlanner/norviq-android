package org.norviq.core.model.auth

import kotlinx.serialization.KSerializer
import kotlinx.serialization.SerializationException
import kotlinx.serialization.descriptors.SerialDescriptor
import kotlinx.serialization.descriptors.buildClassSerialDescriptor
import kotlinx.serialization.encoding.Decoder
import kotlinx.serialization.encoding.Encoder
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonDecoder
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.serializer

/**
 * Reads the answer to a sign-in in the order of `AuthHTTPClient.swift`: an outcome with a status, the same inside
 * `data`, or a bare session, which an older server sends. Nothing writes an outcome.
 */
object AuthLoginOutcomeSerializer : KSerializer<AuthLoginOutcome> {
    override val descriptor: SerialDescriptor = buildClassSerialDescriptor("org.norviq.AuthLoginOutcome")

    override fun deserialize(decoder: Decoder): AuthLoginOutcome {
        val input = decoder as JsonDecoder
        val root = input.decodeJsonElement() as? JsonObject
        val bodies = listOfNotNull(root, root?.get("data") as? JsonObject)
        return bodies.firstNotNullOfOrNull { input.json.outcomeIn(it) }
            ?: bodies.firstNotNullOfOrNull { input.json.sessionIn(it) }
            ?: throw SerializationException("Not the answer to a sign-in")
    }

    override fun serialize(encoder: Encoder, value: AuthLoginOutcome): Unit =
        throw SerializationException("The answer to a sign-in is only read")

    private fun Json.outcomeIn(body: JsonObject): AuthLoginOutcome? {
        val status = when ((body.text("status") ?: body.text("kind"))?.lowercase()) {
            "authenticated" -> AuthLoginOutcomeStatus.AUTHENTICATED
            "mfarequired" -> AuthLoginOutcomeStatus.MFA_REQUIRED
            else -> return null
        }
        return try {
            val outcome = AuthLoginOutcome(
                status,
                auth = body.present("auth")?.let { decodeFromJsonElement(serializer<AuthResponse>(), it) },
                mfa = (body.present("mfa") ?: body.present("challenge"))
                    ?.let { decodeFromJsonElement(serializer<AuthMfaChallengeResponse>(), it) }
            )
            // A status without what it announces is no outcome; the session may be beside it or inside `data`.
            val content: Any? = when (status) {
                AuthLoginOutcomeStatus.AUTHENTICATED -> outcome.auth
                AuthLoginOutcomeStatus.MFA_REQUIRED -> outcome.mfa
            }
            outcome.takeIf { content != null }
        } catch (_: SerializationException) {
            // As iOS does: what does not fit this form may fit the next one.
            null
        }
    }

    private fun Json.sessionIn(body: JsonObject): AuthLoginOutcome? = body.present("token")?.let {
        AuthLoginOutcome(
            AuthLoginOutcomeStatus.AUTHENTICATED,
            auth = decodeFromJsonElement(serializer<AuthResponse>(), body)
        )
    }

    private fun JsonObject.present(key: String) = get(key)?.takeUnless { it is JsonNull }

    private fun JsonObject.text(key: String) = (get(key) as? JsonPrimitive)?.takeIf { it.isString }?.content
}
