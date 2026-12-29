package org.norviq.core.network

import java.util.Base64
import java.util.UUID
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

private const val PARTS = 3

/** `UUID.fromString` also takes "1-1-1-1-1". */
private val UUID_TEXT = Regex("[0-9a-fA-F]{8}(-[0-9a-fA-F]{4}){3}-[0-9a-fA-F]{12}")

/** What `internal/auth/session.go` in the backend puts into a token, as far as this app reads it. */
@Serializable
private class Claims(val userId: String? = null)

private val json = Json { ignoreUnknownKeys = true }

/**
 * Whose session this is, or null if the token does not say. Good for telling analytics who uses the app and for
 * nothing else: nobody has checked the signature.
 */
val SessionTokens.userId: UUID? get() = userIdIn(accessToken)

/** The `userId` in the payload of the JWT [accessToken]; null if that is no JWT or no UUID. */
internal fun userIdIn(accessToken: String): UUID? {
    val payload = accessToken.split('.').takeIf { it.size == PARTS }?.get(1) ?: return null
    return try {
        json.decodeFromString<Claims>(Base64.getUrlDecoder().decode(payload).decodeToString())
            .userId
            ?.takeIf(UUID_TEXT::matches)
            ?.let(UUID::fromString)
    } catch (_: IllegalArgumentException) {
        // Neither Base64 nor JSON. The exception is dropped on purpose: its message quotes the token.
        null
    }
}
