package org.norviq.core.datastore

import java.time.Instant
import java.time.format.DateTimeParseException
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import org.norviq.core.common.AppEnvironment
import org.norviq.core.network.SessionTokens

/** Another version of the app may have written more fields. */
private val json = Json { ignoreUnknownKeys = true }

/** [SessionTokens] as they are saved. Not a data class, whose `toString` would print the tokens. */
@Serializable
private class SavedSession(
    val accessToken: String,
    val refreshToken: String,
    /** ISO 8601, null if unknown. */
    val accessExpiresAt: String?,
    val sessionId: String,
    /** The name of an [AppEnvironment]. */
    val environment: String,
    /** Not in the files of the first version. */
    val username: String = ""
)

internal fun SessionTokens.toBytes(): ByteArray = json
    .encodeToString(
        SavedSession(accessToken, refreshToken, accessExpiresAt?.toString(), sessionId, environment.name, username)
    ).encodeToByteArray()

/** Null if [bytes] are no session. The exceptions are dropped on purpose: their messages quote the tokens. */
internal fun sessionFrom(bytes: ByteArray): SessionTokens? = try {
    json.decodeFromString<SavedSession>(bytes.decodeToString()).run {
        SessionTokens(
            accessToken = accessToken,
            refreshToken = refreshToken,
            accessExpiresAt = accessExpiresAt?.let(Instant::parse),
            sessionId = sessionId,
            environment = AppEnvironment.valueOf(environment),
            username = username
        )
    }
} catch (_: IllegalArgumentException) {
    null
} catch (_: DateTimeParseException) {
    null
}
