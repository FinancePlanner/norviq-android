package org.norviq.core.domain.auth

private const val MIN_PASSWORD_LENGTH = 8
private const val STRONG_SCORE = 5
private const val MEDIUM_SCORE = 3

private val EMAIL = Regex("""^[a-zA-Z0-9._%+\-]+@[a-zA-Z0-9.\-]+\.[a-zA-Z]{2,}$""")
private val USERNAME = Regex("""^[a-zA-Z0-9_]{4,30}$""")

// The general categories of Unicode that the character sets of iOS are made of. `Character.isUpperCase` and
// `isLowerCase` are other sets: the one lacks the titlecase letters, the other takes the ordinals `ª` and `º`.
private val UPPERCASE = categories(Character.UPPERCASE_LETTER, Character.TITLECASE_LETTER)
private val LOWERCASE = categories(Character.LOWERCASE_LETTER)
private val SYMBOLS = categories(
    Character.CONNECTOR_PUNCTUATION,
    Character.DASH_PUNCTUATION,
    Character.START_PUNCTUATION,
    Character.END_PUNCTUATION,
    Character.INITIAL_QUOTE_PUNCTUATION,
    Character.FINAL_QUOTE_PUNCTUATION,
    Character.OTHER_PUNCTUATION,
    Character.MATH_SYMBOL,
    Character.CURRENCY_SYMBOL,
    Character.MODIFIER_SYMBOL,
    Character.OTHER_SYMBOL
)

private fun categories(vararg of: Byte) = of.map(Byte::toInt).toSet()

/**
 * What the sign-in and sign-up forms take, as `AuthValidation.swift` has it. A character is a code point. iOS counts
 * the length in grapheme clusters, which is the same for what people type.
 */
object AuthValidation {
    fun isValidEmail(v: String): Boolean = EMAIL.matches(v)

    fun isValidUsername(v: String): Boolean = USERNAME.matches(v)

    fun isValidPassword(v: String): Boolean = v.codePointCount(0, v.length) >= MIN_PASSWORD_LENGTH

    fun isStrongPassword(v: String): Boolean = passwordStrength(v) == PasswordStrength.STRONG

    /** How many of the five rules [v] meets: length, uppercase, lowercase, digit, and punctuation or symbol. */
    fun passwordRuleScore(v: String): Int {
        val characters = v.codePoints().toArray()
        val categories = characters.map(Character::getType)
        return listOf(
            isValidPassword(v),
            categories.any { it in UPPERCASE },
            categories.any { it in LOWERCASE },
            characters.any(Character::isDigit),
            categories.any { it in SYMBOLS }
        ).count { it }
    }

    fun passwordStrength(v: String): PasswordStrength {
        val score = passwordRuleScore(v)
        return when {
            score >= STRONG_SCORE -> PasswordStrength.STRONG
            score >= MEDIUM_SCORE -> PasswordStrength.MEDIUM
            else -> PasswordStrength.WEAK
        }
    }
}

enum class PasswordStrength { WEAK, MEDIUM, STRONG }
