package org.norviq.core.analytics

import java.net.MalformedURLException
import java.net.URISyntaxException
import java.text.ParseException
import java.time.format.DateTimeParseException
import java.util.Collections
import java.util.IdentityHashMap
import kotlinx.serialization.SerializationException
import org.norviq.core.common.SafeToReport

/** A shorter message, "error" for example, is a word of its own in too many texts. */
private const val MIN_LENGTH_IN_TEXTS = 12

/**
 * The messages of an error and those behind it that must not be repeated, each with what takes its place: [instead]
 * for the message itself, [repeated] for an error with its class, as one made from a cause alone writes it.
 */
internal class Quotes private constructor(private val instead: Map<String, String>, repeated: Map<String, String>) {
    /** Longest first, for one may hold another. */
    private val inTexts =
        (instead.filterKeys { it.length >= MIN_LENGTH_IN_TEXTS } + repeated)
            .entries
            .sortedByDescending { it.key.length }
            .map { (message, instead) -> message.asWholeWords() to instead }

    /** For the message of an error, which is replaced however short it is. */
    fun cutFromValue(value: String) = cutFrom(instead[value] ?: value)

    fun cutFrom(text: String) =
        scrubbed(inTexts.fold(text) { rest, (message, instead) -> message.replace(rest) { instead } })

    companion object {
        val NONE = Quotes(emptyMap(), emptyMap())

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
                errors.filter { it.text in instead }.associate {
                    val name = it.javaClass.name
                    "$name: ${it.text}" to if (it in named) name else "$name: ${instead[it.text]}"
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

/** "main" does not hold the message "in". */
private fun String.asWholeWords(): Regex {
    val start = if (first().isLetterOrDigit()) "(?<![\\p{L}\\p{N}_])" else ""
    val end = if (last().isLetterOrDigit()) "(?![\\p{L}\\p{N}_])" else ""
    return Regex(start + Regex.escape(this) + end)
}
