package org.norviq.core.network

import java.util.Base64
import java.util.UUID
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

private const val ALICE = "0F8FAD5B-D9CB-469F-A165-70867728950E"

class UserIdTest {
    private fun encoded(text: String) = Base64.getUrlEncoder().withoutPadding().encodeToString(text.encodeToByteArray())

    private fun token(payload: String) = "${encoded("""{"alg":"HS256","typ":"JWT"}""")}.${encoded(payload)}.c2ln"

    /** As `internal/auth/session.go` in the backend makes it: a UUID in capitals, dates with fractions. */
    @Test
    fun theUserIsReadFromAToken() {
        val payload = """{"userId":"$ALICE","exp":1766620800.123456,"iat":1766617200.5}"""

        assertEquals(UUID.fromString(ALICE), userIdIn(token(payload)))
        assertEquals(UUID.fromString(ALICE), userIdIn(token(payload.lowercase().replace("userid", "userId"))))
        val session = ClientFixture.tokens().copy(accessToken = token(payload))
        assertEquals(UUID.fromString(ALICE), session.userId)
    }

    /** "-" and "_" take the place of "+" and "/" in a token. */
    @Test
    fun aPayloadInTheAlphabetOfUrlsIsRead() {
        val token = token("""{"name":"\u00bf\u00bf\u00bf>>>???~~~","userId":"$ALICE"}""")
        check('_' in token || '-' in token) { token }

        assertEquals(UUID.fromString(ALICE), userIdIn(token))
    }

    @Test
    fun aTokenWithoutAUuidNamesNobody() {
        val payloads =
            listOf(
                "{}",
                """{"userId":""}""",
                """{"userId":null}""",
                """{"userId":7}""",
                """{"userId":{"id":"$ALICE"}}""",
                """{"userId":["$ALICE"]}""",
                """{"userId":"someone@example.org"}""",
                """{"userId":"1-1-1-1-1"}""",
                """{"userId":" $ALICE"}""",
                """{"userID":"$ALICE"}""",
                """{"user":{"userId":"$ALICE"}}""",
                """["$ALICE"]""",
                "\"$ALICE\"",
                "null",
                "not json",
                "",
                "[".repeat(100_000)
            )

        payloads.forEach { assertNull(it.take(80), userIdIn(token(it))) }
    }

    @Test
    fun whatIsNoTokenNamesNobody() {
        val payload = encoded("""{"userId":"$ALICE"}""")
        listOf("", ".", "..", "...", "A1", payload, "x.$payload", "x.$payload.y.z", "x.!!!.y", "x.\u00e9.y").forEach {
            assertNull(it, userIdIn(it))
        }
    }
}
