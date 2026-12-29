package org.norviq.core.analytics

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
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

    @Test
    fun aSecretInJsonOrAfterAColonNeverSurvives() {
        assertScrubbed("{\"refreshToken\":[removed]", "{\"refreshToken\":\"abc\",\"x\":1}")
        assertScrubbed("{\"password\" : [removed]", "{\"password\" : \"my \\\"pass, word\"}")
        assertScrubbed("{\\\"api_key\\\":[removed]", "{\\\"api_key\\\":\\\"abc\\\"}")
        assertScrubbed("{'secret': [removed]", "{'secret': 'abc'}")
        assertScrubbed("password: [removed]\nclosed", "password: my pass, word\nclosed")
        assertScrubbed("{\"code\":\"[removed]\",\"x\":1}", "{\"code\":\"123456\",\"x\":1}")
        assertScrubbed("code: [removed]", "code: 4/0AbC-d_e")
    }

    /** Up to three digits are the status of an answer, or why a purchase failed. The code of a sign-in is longer. */
    @Test
    fun ofTheCodesOnlyAShortNumberSurvives() {
        val response = "Response{protocol=http/1.1, code=500, message=Server Error, url=https://a.org/s}"
        assertScrubbed(response, response)
        listOf(
            "code=7 debugMessage=owned",
            "code=12",
            "code=-1",
            "code=500.",
            "failed with code=500: Server Error",
            "code: 500",
            "{\"code\":500}",
            // How Play Billing writes its own result.
            "Response Code: BILLING_UNAVAILABLE, Debug Message: none"
        ).forEach { assertScrubbed(it, it) }
        listOf("code=404", "code = 404", "statusCode=404&b=2", "(code=404)", "code=\"404\"", "code=404\nclosed")
            .forEach { assertScrubbed(it, it) }

        listOf("4040", "1234.", "404:a", "123456", "404a", "404-1", "404.5", "a404", "4O4").forEach {
            assertScrubbed("code=[removed]", "code=$it")
            assertScrubbed("(code=[removed], b=2)", "(code=$it, b=2)")
            assertScrubbed("code=\"[removed]\"", "code=\"$it\"")
        }
    }

    /** People and messages write a code in groups. */
    @Test
    fun aCodeInGroupsNeverSurvives() {
        listOf("123 456", "12 34 56", "123  456", "123\t456", "123\u00a0456", "1234 5678", "1 2 3 4").forEach {
            assertScrubbed("code: [removed]", "code: $it")
            assertScrubbed("code=[removed]. Next", "code=$it. Next")
            assertScrubbed("{\"code\":\"[removed]\"}", "{\"code\":\"$it\"}")
        }
        // A number after a status looks the same, and is not worth the risk.
        assertScrubbed("code: [removed] retries", "code: 500 3 retries")
        listOf("code: 500", "code=500 2nd try", "code: 500 at 12:30", "code=500\n3 retries").forEach {
            assertScrubbed(it, it)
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

    /** The cut falls between two words, for half an email or half a token would match no rule. */
    @Test
    fun aLongTextIsCutBeforeTheWordThatDoesNotFit() {
        val words = "word ".repeat(1_590)
        assertScrubbed(words + "x".repeat(50), words + "x".repeat(50))

        // The word of 44 fits, but not together with the mark for the cut.
        val cut = scrubbed(words + "x".repeat(44) + " " + "someone@example.org ".repeat(100))

        assertTrue("${cut.length}", cut.length <= 8_000)
        assertFalse(cut.takeLast(60), "someone" in cut)
        assertTrue(cut.takeLast(60), cut.startsWith(words) && cut.endsWith("[removed]"))
        assertScrubbed("[removed]", "x".repeat(8_001))
    }

    /** It runs while the app is crashing. A rule that starts over at every character would take minutes here. */
    @Test(timeout = 10_000)
    fun aHugeTextTakesNoTime() {
        val parts =
            listOf("x", "a.", "https://", "://a?", "?a", "?a=", "@", "x%40", "%25", "eyJ", "-eyJaaaa", "token=") +
                listOf("code=", "code: a", "code: 1 ", "code: 1 1x", "1 ", "key")
        parts.forEach { scrubbed(it.repeat(200_000 / it.length)) }
    }

    private companion object {
        const val BODY_QUOTED = "Unexpected token at path: \$.a\nJSON input: {\"cash\": 1234.56,\n \"note\": \"sell\"}"
    }
}
