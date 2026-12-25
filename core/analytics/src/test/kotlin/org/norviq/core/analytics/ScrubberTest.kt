package org.norviq.core.analytics

import org.junit.Assert.assertEquals
import org.junit.Test

class ScrubberTest {
    private fun assertScrubbed(expected: String, text: String) = assertEquals(expected, scrubbed(text))

    @Test
    fun aUrlKeepsItsPathAndLosesTheRest() {
        assertScrubbed(
            "GET https://api.norviq.org/v1/search failed",
            "GET https://api.norviq.org/v1/search?q=my%20note&limit=5#top failed"
        )
        assertScrubbed("{url=http://10.0.2.2:8080/v1/me}", "{url=http://10.0.2.2:8080/v1/me?x=1}")
        assertScrubbed(
            "https://a.org/1 and https://b.org/2, wss://c.org/3",
            "https://a.org/1?a=1 and https://b.org/2?b, wss://c.org/3?token=x"
        )
        assertScrubbed("norviq://reset", "norviq://reset?token=abc")
        assertScrubbed("HTTPS://A.ORG/", "HTTPS://A.ORG/?Q=1")
        assertScrubbed("https://a.org/", "https://me:pass@a.org/")
    }

    @Test
    fun aPathWithoutItsHostLosesTheQueryToo() {
        assertScrubbed("GET /v1/search", "GET /v1/search?q=note&limit=5")
        assertScrubbed("v1/search failed", "v1/search?q=note failed")
    }

    @Test
    fun anAuthorizationValueNeverSurvives() {
        assertScrubbed("Authorization [removed]", "Authorization: Bearer abc.def-ghi")
        assertScrubbed("{accept=[*], authorization [removed]", "{accept=[*], authorization=[Bearer abc], x=[y]}")
        assertScrubbed(
            "Unexpected char in Authorization [removed]",
            "Unexpected char in Authorization value: Token abc"
        )
        assertScrubbed("Authorization [removed]\nHost: a.org", "Authorization: Basic dXNlcjpwYXNz\nHost: a.org")
        assertScrubbed("sent [removed] twice", "sent bearer abcdefgh123= twice")
        assertScrubbed("sent [removed]", "sent eyJhbGciOi.eyJzdWIi.c2lnbmF0dXJl")
    }

    @Test
    fun anEmailNeverSurvives() {
        assertScrubbed("no user [removed]!", "no user first.last+tag@mail.example.org!")
    }

    @Test
    fun whatFollowsJsonInputIsTheBody() {
        assertScrubbed("Unexpected token at path: \$.a\nJSON input: [removed]", BODY_QUOTED)
    }

    @Test
    fun plainTextStaysAsItIs() {
        listOf(
            "",
            "Unable to resolve host \"api.norviq.org\": No address associated with hostname",
            "https://api.norviq.org/v1/stocks/NVDA",
            "What? Why = because",
            "Attempt to invoke virtual method 'int a.b()' on a null object reference",
            "ProGuard/R8 basic usage"
        ).forEach { assertScrubbed(it, it) }
    }

    /** It runs while the app is crashing. */
    @Test(timeout = 2_000)
    fun aHugeTextTakesNoTime() {
        listOf("x", "a.", "https://", "?a", "@", "eyJ").forEach { scrubbed(it.repeat(200_000 / it.length)) }
    }

    private companion object {
        const val BODY_QUOTED = "Unexpected token at path: \$.a\nJSON input: {\"cash\": 1234.56,\n \"note\": \"sell\"}"
    }
}
