package org.norviq.core.model.auth

import kotlinx.serialization.KSerializer
import kotlinx.serialization.SerializationException
import kotlinx.serialization.descriptors.SerialDescriptor
import kotlinx.serialization.descriptors.buildClassSerialDescriptor
import kotlinx.serialization.encoding.Decoder
import kotlinx.serialization.encoding.Encoder
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonDecoder
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.serializer

private const val AUTHENTICATED = "authenticated"
private const val MFA_REQUIRED = "mfaRequired"

/**
 * Reads the answer to a sign-in: an outcome with a status, the same inside `data`, or a bare session, which an older
 * server sends, in the order of `AuthHTTPClient.swift`. An answer that says `mfaRequired` is never a session: without
 * a challenge that can be read it is refused. The iOS sign-in does the same if there is no challenge at all; with one
 * that it cannot read, beside the fields of a session, it signs in. Nothing writes an outcome.
 */
object AuthLoginOutcomeSerializer : KSerializer<AuthLoginOutcome> {
    // With an element `data`, `decodeBareOrEnvelope` leaves an envelope whole, so that a status beside `data` is read.
    override val descriptor: SerialDescriptor = buildClassSerialDescriptor("org.norviq.AuthLoginOutcome") {
        element("data", serializer<JsonElement>().descriptor, isOptional = true)
    }

    override fun deserialize(decoder: Decoder): AuthLoginOutcome {
        val input = decoder as JsonDecoder
        val root = input.decodeJsonElement() as? JsonObject
        val bodies = listOfNotNull(root, root?.get("data") as? JsonObject)
        val outcome = if (bodies.any { it.says(MFA_REQUIRED) }) {
            bodies.firstNotNullOfOrNull { input.json.codeRequestIn(it) }
        } else {
            bodies.firstNotNullOfOrNull { input.json.signInIn(it) }
                ?: bodies.firstNotNullOfOrNull { input.json.sessionIn(it) }
        }
        return outcome ?: throw SerializationException("Not the answer to a sign-in")
    }

    override fun serialize(encoder: Encoder, value: AuthLoginOutcome): Unit =
        throw SerializationException("The answer to a sign-in is only read")

    private fun Json.codeRequestIn(body: JsonObject): AuthLoginOutcome? {
        val challenge = (body.present("mfa") ?: body.present("challenge"))?.takeIf { body.says(MFA_REQUIRED) }
            ?: return null
        return orNull {
            AuthLoginOutcome(
                AuthLoginOutcomeStatus.MFA_REQUIRED,
                mfa = decodeFromJsonElement(serializer<AuthMfaChallengeResponse>(), challenge)
            )
        }
    }

    private fun Json.signInIn(body: JsonObject): AuthLoginOutcome? {
        val session = body.present("auth")
            ?.takeIf { (body.text("status") ?: body.text("kind")).equals(AUTHENTICATED, ignoreCase = true) }
            ?: return null
        return orNull {
            AuthLoginOutcome(
                AuthLoginOutcomeStatus.AUTHENTICATED,
                auth = decodeFromJsonElement(serializer<AuthResponse>(), session)
            )
        }
    }

    private fun Json.sessionIn(body: JsonObject): AuthLoginOutcome? = body.present("token")?.let {
        AuthLoginOutcome(
            AuthLoginOutcomeStatus.AUTHENTICATED,
            auth = decodeFromJsonElement(serializer<AuthResponse>(), body)
        )
    }

    /** As iOS does: what does not fit this form may fit the next one. */
    private fun orNull(decode: () -> AuthLoginOutcome): AuthLoginOutcome? = try {
        decode()
    } catch (_: SerializationException) {
        null
    }

    private fun JsonObject.says(status: String) =
        listOf("status", "kind").any { text(it).equals(status, ignoreCase = true) }

    private fun JsonObject.present(key: String) = get(key)?.takeUnless { it is JsonNull }

    private fun JsonObject.text(key: String) = (get(key) as? JsonPrimitive)?.takeIf { it.isString }?.content
}
