package org.norviq.core.network

import java.time.Instant
import org.junit.Assert.assertEquals
import org.junit.Test
import org.norviq.core.common.AppEnvironment

class SessionTokensTest {
    @Test
    fun toStringHidesBothTokensAndTheUserName() {
        val tokens =
            SessionTokens(
                "access-secret",
                "refresh-secret",
                Instant.EPOCH,
                "session-1",
                AppEnvironment.STAGING,
                username = "valid_user"
            )

        assertEquals(
            "SessionTokens(accessToken=***, refreshToken=***, accessExpiresAt=1970-01-01T00:00:00Z, " +
                "sessionId=session-1, environment=STAGING)",
            tokens.toString()
        )
    }
}
