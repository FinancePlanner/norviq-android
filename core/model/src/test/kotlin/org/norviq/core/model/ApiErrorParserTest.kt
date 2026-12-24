package org.norviq.core.model

import org.junit.Assert.assertEquals
import org.junit.Test

class ApiErrorParserTest {
    private fun fixture(name: String): String =
        checkNotNull(javaClass.getResource("/errors/$name.json")) { "missing fixture $name" }.readText()

    @Test
    fun standardEnvelope() {
        assertEquals(
            ApiError.Http(404, "not_found", "Stock not found", "r1"),
            parseApiError(404, fixture("not-found"))
        )
    }

    @Test
    fun standardEnvelopeKeepsDetails() {
        assertEquals(
            ApiError.Http(
                status = 400,
                code = "bad_request",
                message = "Invalid fields",
                requestId = "r2",
                details = mapOf("symbol" to "required", "shares" to "must be positive")
            ),
            parseApiError(400, fixture("details"))
        )
    }

    @Test
    fun detailsSkipValuesThatAreNotStrings() {
        val error = parseApiError(400, """{"reason":"Bad","details":{"a":"x","b":1,"c":null,"d":{}}}""")
        assertEquals(mapOf("a" to "x"), (error as ApiError.Http).details)
        val notAnObject = parseApiError(400, """{"reason":"Bad","details":"x"}""")
        assertEquals(emptyMap<String, String>(), (notAnObject as ApiError.Http).details)
    }

    @Test
    fun upgradeRequiredWithoutLimit() {
        assertEquals(
            ApiError.UpgradeRequired(
                message = "Upgrade required. feature=advanced_research plan=free required=pro",
                feature = "advanced_research",
                plan = "free",
                requiredPlan = "pro",
                limit = null,
                current = null
            ),
            parseApiError(403, fixture("upgrade-required"))
        )
    }

    @Test
    fun upgradeRequiredWithLimit() {
        assertEquals(
            ApiError.UpgradeRequired(
                message = "Upgrade required. feature=holdings plan=free limit=5 current=5",
                feature = "holdings",
                plan = "free",
                requiredPlan = "pro",
                limit = 5,
                current = 5
            ),
            parseApiError(403, fixture("upgrade-required-limit"))
        )
    }

    @Test
    fun upgradeFieldsComeFromTheJsonNotTheMessage() {
        val body = """{"code":"upgrade_required","error":"feature=holdings plan=free limit=5 current=5"}"""
        assertEquals(
            ApiError.UpgradeRequired("feature=holdings plan=free limit=5 current=5", null, null, null, null, null),
            parseApiError(403, body)
        )
    }

    @Test
    fun aiConsentRequired() {
        assertEquals(ApiError.AiConsentRequired("AI_CONSENT_REQUIRED"), parseApiError(403, fixture("ai-consent")))
    }

    @Test
    fun unauthorized() {
        val body = """{"error":true,"code":"unauthorized","reason":"Token expired"}"""
        assertEquals(ApiError.Unauthorized("Token expired"), parseApiError(401, body))
    }

    @Test
    fun any401IsUnauthorizedWhateverTheBody() {
        listOf(null, "", "<html>nope</html>", "{broken").forEach { body ->
            assertEquals(ApiError.Unauthorized("HTTP 401"), parseApiError(401, body))
        }
    }

    @Test
    fun a401IsUnauthorizedEvenWhenTheCodeAsksForAnUpgrade() {
        assertEquals(
            ApiError.Unauthorized("Upgrade required. feature=advanced_research plan=free required=pro"),
            parseApiError(401, fixture("upgrade-required"))
        )
    }

    @Test
    fun refusalBodiesGiveTheirReason() {
        assertEquals(
            ApiError.Http(422, null, "Some trades could not be recorded", null),
            parseApiError(422, fixture("trades-refusal"))
        )
        assertEquals(
            ApiError.Http(422, "symbol_collision", "Symbols collide", null),
            parseApiError(422, fixture("holdings-refusal"))
        )
    }

    @Test
    fun messageLookupOrder() {
        val cases =
            mapOf(
                """{"reason":"a","error":"b"}""" to "a",
                """{"error":"b","data":{"error":"c"}}""" to "b",
                """{"error":true,"data":{"error":"Bad month","message":"d"}}""" to "Bad month",
                """{"data":{"message":"d"},"message":"e"}""" to "d",
                """{"message":"Nope","detail":"f"}""" to "Nope",
                """{"detail":"f"}""" to "f",
                """{"reason":"  ","message":"Nope"}""" to "Nope",
                """{"reason":7,"message":"Nope"}""" to "Nope"
            )
        cases.forEach { (body, message) -> assertEquals(body, message, parseApiError(400, body).message) }
    }

    @Test
    fun shortPlainTextIsTheMessage() {
        assertEquals("Forbidden", parseApiError(403, "Forbidden").message)
        assertEquals("404 page not found", parseApiError(404, "404 page not found\n").message)
        assertEquals("x".repeat(200), parseApiError(500, "x".repeat(200)).message)
    }

    @Test
    fun anythingElseGivesTheStatus() {
        val bodies =
            listOf(
                null,
                "",
                "  \n ",
                "<html>Bad Gateway</html>",
                "x".repeat(201),
                "first line\nsecond line",
                "first line\rsecond line",
                """{"error":true}""",
                """{"unexpected":"shape"}""",
                """{"reason":"cut off""",
                """["a"]""",
                "\"quoted\"",
                "null",
                "true",
                "false",
                "12"
            )
        bodies.forEach { body ->
            assertEquals("body: $body", ApiError.Http(502, null, "HTTP 502", null), parseApiError(502, body))
        }
    }

    @Test
    fun exceptionCarriesTheError() {
        val error = ApiError.Network("offline")
        val exception = ApiException(error)
        assertEquals(error, exception.error)
        assertEquals("offline", exception.message)
        assertEquals("bad", ApiException(ApiError.Decoding("bad")).message)
    }
}
