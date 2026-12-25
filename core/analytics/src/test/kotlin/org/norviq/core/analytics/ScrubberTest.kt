package org.norviq.core.analytics

import org.junit.Assert.assertEquals
import org.junit.Test

class ScrubberTest {
    private fun assertScrubbed(expected: String, text: String) = assertEquals(expected, scrubbed(text))

    @Test
    fun aUrlKeepsItsPathAndLosesTheRestOfTheLine() {
        assertScrubbed(
            "GET https://api.norviq.org/v1/search",
            "GET https://api.norviq.org/v1/search?q=my%20note&limit=5#top failed"
        )
        assertScrubbed("{url=http://10.0.2.2:8080/v1/me", "{url=http://10.0.2.2:8080/v1/me?x=1}")
        assertScrubbed("https://a.org/1", "https://a.org/1?a=1 and https://b.org/2?b, wss://c.org/3?token=x")
        assertScrubbed("https://a.org/1 and https://b.org/2", "https://a.org/1 and https://b.org/2#b")
        assertScrubbed("GET https://a.org/1\nclosed", "GET https://a.org/1?a=1 b\nclosed")
        assertScrubbed("GET https://a.org/1\r\nclosed", "GET https://a.org/1#a b\r\nclosed")
        assertScrubbed("norviq://reset", "norviq://reset?token=abc")
        assertScrubbed("HTTPS://A.ORG/", "HTTPS://A.ORG/?Q=1")
        assertScrubbed("https://a.org/", "https://me:pass@a.org/")
    }

    /** What somebody typed is not always encoded: a space or a quote does not end it. */
    @Test
    fun aQueryDoesNotEndAtTheFirstSpaceOrQuote() {
        listOf(' ', '\'', '"', '<', '>', '\t').forEach {
            assertScrubbed("https://a.org/s", "https://a.org/s?note=sell${it}all&amount=1234.56")
            assertScrubbed("https://a.org/s", "https://a.org/s#sell${it}all 1234.56")
            assertScrubbed("v1/s", "v1/s?note=sell${it}all&amount=1234.56")
        }
        assertScrubbed("https://a.org/my notes", "https://a.org/my notes?sell all 1234.56")
    }

    @Test
    fun aPathWithoutItsHostLosesTheQueryToo() {
        assertScrubbed("GET /v1/search", "GET /v1/search?q=note&limit=5")
        assertScrubbed("v1/search", "v1/search?q=note failed")
    }

    @Test
    fun aNamedSecretNeverSurvives() {
        assertScrubbed("Login(password=[removed]", "Login(password=my pass, word)")
        assertScrubbed("access_token=[removed]\nclosed", "access_token=abc def\nclosed")
        assertScrubbed("apiKey=[removed]", "apiKey=abc")
        assertScrubbed("client_SECRET = [removed]", "client_SECRET = a&b")
        assertScrubbed("Exchange(code=[removed], state=ok)", "Exchange(code=4/0AbC-d_e, state=ok)")
        assertScrubbed("a=1&code=[removed]&b=2", "a=1&code=123456&b=2")
    }

    /** Three digits are the status of an answer. The code of a sign-in is longer. */
    @Test
    fun ofTheCodesOnlyAnHttpStatusSurvives() {
        val response = "Response{protocol=http/1.1, code=500, message=Server Error, url=https://a.org/s}"
        assertScrubbed(response, response)
        listOf("code=404", "code = 404", "statusCode=404&b=2", "(code=404)", "code=\"404\"", "code=404\nclosed")
            .forEach { assertScrubbed(it, it) }

        listOf("40", "4040", "123456", "404a", "404-1", "404.5", "a404", "4O4").forEach {
            assertScrubbed("code=[removed]", "code=$it")
            assertScrubbed("(code=[removed], b=2)", "(code=$it, b=2)")
            assertScrubbed("code=\"[removed]\"", "code=\"$it\"")
        }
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
        assertScrubbed("GET /v1/users/[removed]/plan", "GET /v1/users/first.last%2Btag%40example.org/plan")
        assertScrubbed("/users/[removed]", "/users/someone%2540example.org")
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

    /** It runs while the app is crashing. A rule that starts over at every character would take minutes here. */
    @Test(timeout = 10_000)
    fun aHugeTextTakesNoTime() {
        val parts =
            listOf("x", "a.", "https://", "://a?", "?a", "?a=", "@", "x%40", "%25", "eyJ", "token=", "code=", "key")
        parts.forEach { scrubbed(it.repeat(200_000 / it.length)) }
    }

    private companion object {
        const val BODY_QUOTED = "Unexpected token at path: \$.a\nJSON input: {\"cash\": 1234.56,\n \"note\": \"sell\"}"
    }
}
