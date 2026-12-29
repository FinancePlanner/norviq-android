package org.norviq.core.analytics

private const val REMOVED = "[removed]"

/** No message needs more, and some rules below get slow when a long text is made to be hard on them. */
private const val MAX_LENGTH = 8_000

/** Where kotlinx.serialization starts to quote what it could not decode. */
private const val JSON_INPUT = "JSON input:"

/** To the end of the line: the value comes after a colon, in brackets, or after words of its own. */
private val AUTHORIZATION = Regex("(?i)(authorization)[^\r\n]*")
private val CREDENTIALS = Regex("(?i)\\b(?:bearer|basic)\\s+[\\w.~+/=-]{8,}")
private val TOKEN = Regex("\\beyJ[\\w-]{4,}\\.[\\w-]+(?:\\.[\\w-]*)?")

/** Also as it is written in a path, where "@" is "%40", or "%2540" once that was encoded again. */
private val EMAIL =
    Regex("[^\\s@\"'<>(),;:=\\[\\]{}/]{1,64}(?:@|%(?:25){0,3}40)[\\w-]{1,63}(?:\\.[\\w-]{1,63})+")

/** A quote, as it is or in JSON that is itself in a text of JSON. */
private const val QUOTE = "(?:\\\\{0,3}[\"'])?"

/** To the end of the line, for a password can hold a space or a comma. */
private val SECRET = Regex("(?i)((?:token|key|secret|password)$QUOTE[ \t]{0,3}[=:][ \t]{0,3})[^\r\n]+")

/**
 * The code of a sign-in. Up to three digits stay: they are the status of an HTTP answer, or say why a purchase failed.
 * After a colon a name without digits stays too, for Play Billing writes "Response Code: BILLING_UNAVAILABLE".
 */
private const val IN_A_CODE = "[^\\s&,;(){}\\[\\]\"'<>]"

/** "123 456", as people write the code of a sign-in. A status with a number after it looks the same. */
private const val IN_GROUPS = "[0-9]+(?:[ \t\u00a0]{1,3}[0-9]+)+(?!\\w)"
private const val NO_SHORT_NUMBER = "(?!-?[0-9]{1,3}[.:]?(?!$IN_A_CODE))"
private val CODE =
    Regex(
        "(?i)(code$QUOTE[ \t]{0,3}(?:=|:(?=[ \t]{0,3}$QUOTE$IN_A_CODE*[0-9]))[ \t]{0,3}$QUOTE)" +
            "(?:$IN_GROUPS|$NO_SHORT_NUMBER$IN_A_CODE+)"
    )

// These run while the app is crashing. The possessive "*+" keeps them from trying a huge text again and again.
private val USER_INFO = Regex("://[^\\s/?#@\"'<>]{1,200}@")

/** To the end of the line: what somebody typed into a query is not always encoded, so a space does not end it. */
private val URL = Regex("(://[^\r\n?#]*+)(?:[?#][^\r\n]*)?")
private val QUERY = Regex("\\?[^\\s?\"'<>=]{1,100}=[^\r\n]*")

/** The start of [text] without queries and fragments of URLs, credentials, named secrets, emails and quoted JSON. */
internal fun scrubbed(text: String): String = text
    .shortened()
    .withoutJsonInput()
    .replace(AUTHORIZATION, "$1 $REMOVED")
    .replace(CREDENTIALS, REMOVED)
    .replace(TOKEN, REMOVED)
    .replace(USER_INFO, "://")
    .replace(URL, "$1")
    .replace(QUERY, "")
    .replace(SECRET, "$1$REMOVED")
    .replace(CODE, "$1$REMOVED")
    .replace(EMAIL, REMOVED)

/** Cut between two words, for half an email or half a token would match no rule. */
private fun String.shortened(): String =
    if (length <= MAX_LENGTH) this else take(MAX_LENGTH - REMOVED.length).dropLastWhile { !it.isWhitespace() } + REMOVED

private fun String.withoutJsonInput(): String {
    val start = indexOf(JSON_INPUT)
    return if (start < 0) this else "${take(start)}$JSON_INPUT $REMOVED"
}
