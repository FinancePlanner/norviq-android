package org.norviq.core.analytics

private const val REMOVED = "[removed]"

/** Where kotlinx.serialization starts to quote what it could not decode. */
private const val JSON_INPUT = "JSON input:"

/** To the end of the line: the value comes after a colon, in brackets, or after words of its own. */
private val AUTHORIZATION = Regex("(?i)(authorization)[^\r\n]*")
private val CREDENTIALS = Regex("(?i)\\b(?:bearer|basic)\\s+[\\w.~+/=-]{8,}")
private val TOKEN = Regex("\\beyJ[\\w-]{4,}\\.[\\w-]+(?:\\.[\\w-]*)?")
private val EMAIL = Regex("[^\\s@\"'<>(),;:=\\[\\]{}]{1,64}@[\\w-]{1,63}(?:\\.[\\w-]{1,63})+")

// These run while the app is crashing. The possessive "*+" keeps them from trying a huge text again and again.
private val USER_INFO = Regex("://[^\\s/?#@\"'<>]{1,200}@")
private val URL = Regex("://[^\\s?#\"'<>]*+(?:[?#][^\\s\"'<>]*+)?")
private val QUERY = Regex("\\?[^\\s?\"'<>=]{1,100}=[^\\s\"'<>]*+")

/** [text] without queries and fragments of URLs, credentials, emails and quoted JSON. */
internal fun scrubbed(text: String): String = text
    .withoutJsonInput()
    .replace(AUTHORIZATION, "$1 $REMOVED")
    .replace(CREDENTIALS, REMOVED)
    .replace(TOKEN, REMOVED)
    .replace(USER_INFO, "://")
    .replace(URL) { it.value.withoutQuery() }
    .replace(QUERY) { it.value.withoutQuery() }
    .replace(EMAIL, REMOVED)

private fun String.withoutJsonInput(): String {
    val start = indexOf(JSON_INPUT)
    return if (start < 0) this else "${take(start)}$JSON_INPUT $REMOVED"
}

/** Leaves what closes the sentence or the object around the URL, as in `Response{url=https://a.org/?b=c}`. */
private fun String.withoutQuery(): String {
    val start = indexOfAny(charArrayOf('?', '#'))
    return if (start < 0) this else take(start) + drop(start).takeLastWhile { it in ",;.)]}" }
}
