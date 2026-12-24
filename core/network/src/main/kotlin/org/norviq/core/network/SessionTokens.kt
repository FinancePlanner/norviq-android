package org.norviq.core.network

import java.time.Instant
import org.norviq.core.common.AppEnvironment

/** The tokens of one signed-in session. */
data class SessionTokens(
    val accessToken: String,
    val refreshToken: String,
    /** When the access token stops working, if known. */
    val accessExpiresAt: Instant?,
    /** Random, new at every sign-in and kept across refreshes. */
    val sessionId: String,
    /** The environment that issued the tokens, and the only one they may be sent to. */
    val environment: AppEnvironment
) {
    /** Leaves the tokens out: this can end up in a log or a crash report. */
    override fun toString(): String = "SessionTokens(accessToken=***, refreshToken=***, " +
        "accessExpiresAt=$accessExpiresAt, sessionId=$sessionId, environment=$environment)"
}
