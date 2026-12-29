package org.norviq.core.common

/** A language the app is translated into. */
enum class AppLanguage(val tag: String) {
    ENGLISH("en"),
    PORTUGUESE_PT("pt-PT");

    companion object {
        /** The language for a BCP 47 [tag]; English for any tag the app has no translation for. */
        fun fromTag(tag: String?): AppLanguage = when (tag) {
            PORTUGUESE_PT.tag, "pt" -> PORTUGUESE_PT
            else -> ENGLISH
        }
    }
}
