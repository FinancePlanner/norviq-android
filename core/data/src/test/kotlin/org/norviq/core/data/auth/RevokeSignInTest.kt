package org.norviq.core.data.auth

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.norviq.core.common.AppEnvironment.PRODUCTION
import org.norviq.core.common.AppEnvironment.STAGING
import org.norviq.core.network.SessionTokens

class RevokeSignInTest {
    @get:Rule
    internal val server = AuthServer()
    private val tokens = SessionTokens("token-123", "refresh-123", null, "session-1", STAGING)

    private fun revoke() = server.run { RevokeSignIn(server.api, server.environments).beforeEnd(tokens) }

    @Test
    fun theServerIsToldOnceWithTheRefreshTokenAlone() {
        server.answer(204)

        revoke()

        val request = server.request()
        assertEquals("POST", request.method)
        assertEquals("/v1/auth/logout", request.url.encodedPath)
        assertEquals("""{"refreshToken":"refresh-123"}""", request.body?.utf8())
        assertNull(request.headers["Authorization"])
        assertEquals(1, server.requests)
    }

    /** Signing out goes on, and asks no second time. */
    @Test
    fun aRefusalOrALostConnectionIsNoFailure() {
        listOf<() -> Unit>({ server.answer(400) }, { server.answer(500) }, { server.disconnect() })
            .forEachIndexed { before, answer ->
                answer()

                revoke()

                assertEquals("/v1/auth/logout", server.request().url.encodedPath)
                assertEquals(before + 1, server.requests)
            }
    }

    /** The settings can say another one for a moment. A token goes to nobody but the server it is from. */
    @Test
    fun theTokenDoesNotGoToAnotherEnvironment() {
        server.environment = PRODUCTION

        revoke()

        assertEquals(0, server.requests)
    }
}
