package org.norviq.core.network

import java.time.Duration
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
    val environment: AppEnvironment,
    /** The name the user is greeted with. Empty in a session that an older version of the app has saved. */
    val username: String = ""
) {
    /** Leaves the tokens and the name out: this can end up in a log or a crash report. */
    override fun toString(): String = "SessionTokens(accessToken=***, refreshToken=***, " +
        "accessExpiresAt=$accessExpiresAt, sessionId=$sessionId, environment=$environment)"
}

/** Whether the access token stops working by [now] plus [leeway]; false if nobody knows when it does. */
internal fun SessionTokens.expiresWithin(leeway: Duration, now: Instant): Boolean =
    accessExpiresAt != null && !accessExpiresAt.isAfter(now.plus(leeway))
