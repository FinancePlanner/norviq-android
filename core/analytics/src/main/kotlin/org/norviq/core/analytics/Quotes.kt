package org.norviq.core.analytics

import java.net.MalformedURLException
import java.net.URISyntaxException
import java.text.ParseException
import java.time.format.DateTimeParseException
import java.util.Collections
import java.util.IdentityHashMap
import kotlinx.serialization.SerializationException
import org.norviq.core.common.SafeToReport

/** A shorter message is a word of its own in too many texts, "error" for example, or a part of one. */
private const val LONG_ENOUGH = 12

/**
 * The messages of an error and those behind it that must not be repeated, each with what takes its place: [instead]
 * for the message itself, [repeated] for an error with its class, as one made from a cause alone writes it.
 */
internal class Quotes private constructor(private val instead: Map<String, String>, repeated: List<Repeated>) {
    /** A [message] behind the class of its error. Whether it is short does not depend on the class. */
    private class Repeated(val className: String, val message: String, val instead: String)

    /** Longest first, for one may hold another. A short one with a digit can be an amount. */
    private val inTexts =
        (
            instead
                .filterKeys { it.length >= LONG_ENOUGH || it.any(Char::isDigit) }
                .map { (message, instead) -> Repeated("", message, instead) } + repeated
            )
            .sortedByDescending { it.className.length + it.message.length }
            .map { Regex(Regex.escape(it.className) + it.message.asPattern()) to it.instead }

    /** For the message of an error, which is replaced however short it is. */
    fun cutFromValue(value: String) = cutFrom(instead[value] ?: value)

    fun cutFrom(text: String) =
        scrubbed(inTexts.fold(text) { rest, (message, instead) -> message.replace(rest) { instead } })

    companion object {
        val NONE = Quotes(emptyMap(), emptyList())

        fun of(throwable: Throwable): Quotes {
            val errors = throwable.andAllBehindIt().filterNot { it.message.isNullOrEmpty() }
            val (named, others) = errors.partition { it.quotesWhatItCouldNotRead() }
            // Several errors can have the same message. Then a class name wins, for it repeats nothing, and a report
            // that is the message itself does not speak for the others.
            val instead =
                others
                    .filter { it is SafeToReport && it.report != it.text }
                    .associate { it.text to (it as SafeToReport).report } +
                    named.associate { it.text to it.javaClass.name }
            val repeated =
                errors.filter { it.text in instead }.map {
                    val name = it.javaClass.name
                    Repeated("$name: ", it.text, if (it in named) name else "$name: ${instead[it.text]}")
                }
            return Quotes(instead, repeated)
        }
    }
}

private val Throwable.text get() = message.orEmpty()

/** This error, its causes and its suppressed errors, each once: a cause can lead back to where it came from. */
private fun Throwable.andAllBehindIt(): List<Throwable> {
    val seen = Collections.newSetFromMap(IdentityHashMap<Throwable, Boolean>())
    val found = mutableListOf<Throwable>()
    val next = ArrayDeque(listOf(this))
    while (next.isNotEmpty()) {
        val error = next.removeFirst()
        if (seen.add(error)) {
            found += error
            next += listOfNotNull(error.cause) + error.suppressed
        }
    }
    return found
}

private fun Throwable.quotesWhatItCouldNotRead() = this is SerializationException ||
    this is NumberFormatException ||
    this is DateTimeParseException ||
    this is ParseException ||
    this is URISyntaxException ||
    this is MalformedURLException

/** This as a pattern. "main" does not hold the message "in", but a long one is found wherever it stands. */
private fun String.asPattern(): String {
    val short = length < LONG_ENOUGH
    // An amount can have its currency right next to it. Only another digit makes it another number.
    val neighbour = if (any(Char::isDigit)) "\\p{N}" else "[\\p{L}\\p{N}_]"
    val start = if (short && first().isLetterOrDigit()) "(?<!$neighbour)" else ""
    val end = if (short && last().isLetterOrDigit()) "(?!$neighbour)" else ""
    return start + Regex.escape(this) + end
}
