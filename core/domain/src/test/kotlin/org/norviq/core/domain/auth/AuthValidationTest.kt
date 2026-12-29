package org.norviq.core.domain.auth

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** The tests of `AuthValidationTests.swift`, with more values, and what iOS does that Java alone would not. */
class AuthValidationTest {
    @Test
    fun takesAnEmailAddress() {
        listOf("user@example.com", "a.b+c@sub.domain.io").forEach {
            assertTrue(it, AuthValidation.isValidEmail(it))
        }
    }

    @Test
    fun refusesWhatIsNoEmailAddress() {
        listOf(
            "invalid-email",
            "user@",
            "@example.com",
            "userexample.com",
            "user@domain",
            "user@domain.c",
            " user@example.com"
        ).forEach { assertFalse(it, AuthValidation.isValidEmail(it)) }
    }

    @Test
    fun takesAUsernameOfLettersDigitsAndUnderscores() {
        listOf("john_doe_123", "john_doe1", "abcd", "a".repeat(30)).forEach {
            assertTrue(it, AuthValidation.isValidUsername(it))
        }
    }

    @Test
    fun refusesAUsernameOfOtherCharactersOrLength() {
        listOf("ab", "john.doe", "john-doe", "abc", "a".repeat(31), "joão").forEach {
            assertFalse(it, AuthValidation.isValidUsername(it))
        }
    }

    @Test
    fun takesAPasswordOfEightCharacters() {
        listOf("Password123", "12345678").forEach { assertTrue(it, AuthValidation.isValidPassword(it)) }
    }

    @Test
    fun refusesAShorterPassword() {
        // The last is seven characters in eight chars.
        listOf("short", "1234567", "123456\uD83D\uDE00").forEach {
            assertFalse(it, AuthValidation.isValidPassword(it))
        }
    }

    @Test
    fun aPasswordThatMeetsEveryRuleIsStrong() {
        listOf("Password123!", "Password1!").forEach { assertTrue(it, AuthValidation.isStrongPassword(it)) }
    }

    @Test
    fun aPasswordWithoutASymbolIsNotStrong() {
        listOf("Password123", "Password1").forEach { assertFalse(it, AuthValidation.isStrongPassword(it)) }
    }

    @Test
    fun countsTheRulesAPasswordMeets() {
        mapOf("" to 0, "abc" to 1, "Password1" to 4, "Password1!" to 5, "Passwörd1€" to 5).forEach {
            assertEquals(it.key, it.value, AuthValidation.passwordRuleScore(it.key))
        }
    }

    /** One of each general category of punctuation and symbols that the tests above do not reach. */
    @Test
    fun everyKindOfSymbolCounts() {
        listOf("_", "-", "(", ")", "\u00AB", "\u00BB", "+", "^").forEach {
            assertEquals(it, 5, AuthValidation.passwordRuleScore("Password1$it"))
        }
    }

    /** `Character.isLowerCase` would take the ordinal, and `isUpperCase` would not take the titlecase letter. */
    @Test
    fun tellsTheCaseOfALetterAsIosDoes() {
        assertEquals(4, AuthValidation.passwordRuleScore("PASSWORD1!º"))
        assertEquals(1, AuthValidation.passwordRuleScore("\u01C5"))
    }

    /** Each is two chars, and neither char alone is a symbol or a letter. */
    @Test
    fun readsACharacterOfTwoCharsAsOne() {
        val emoji = "\uD83D\uDE00"
        val boldCapital = "\uD835\uDC00"

        assertEquals(5, AuthValidation.passwordRuleScore("Password1$emoji"))
        assertEquals(1, AuthValidation.passwordRuleScore(boldCapital))
    }

    @Test
    fun namesTheStrengthOfAPassword() {
        mapOf(
            "abc" to PasswordStrength.WEAK,
            "Password" to PasswordStrength.MEDIUM,
            "Password123" to PasswordStrength.MEDIUM,
            "Password123!" to PasswordStrength.STRONG,
            "Password1!" to PasswordStrength.STRONG
        ).forEach { assertEquals(it.key, it.value, AuthValidation.passwordStrength(it.key)) }
    }
}
