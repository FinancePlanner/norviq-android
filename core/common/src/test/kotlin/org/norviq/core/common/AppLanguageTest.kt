package org.norviq.core.common

import org.junit.Assert.assertEquals
import org.junit.Test

class AppLanguageTest {
    @Test
    fun portugueseTagsGiveEuropeanPortuguese() {
        assertEquals(AppLanguage.PORTUGUESE_PT, AppLanguage.fromTag("pt-PT"))
        assertEquals(AppLanguage.PORTUGUESE_PT, AppLanguage.fromTag("pt"))
    }

    @Test
    fun anythingElseGivesEnglish() {
        assertEquals(AppLanguage.ENGLISH, AppLanguage.fromTag("en"))
        assertEquals(AppLanguage.ENGLISH, AppLanguage.fromTag("fr"))
        assertEquals(AppLanguage.ENGLISH, AppLanguage.fromTag(null))
    }

    @Test
    fun onlyTheExactPortugueseTagsMatch() {
        assertEquals(AppLanguage.ENGLISH, AppLanguage.fromTag("pt-BR"))
        assertEquals(AppLanguage.ENGLISH, AppLanguage.fromTag("pt-pt"))
    }

    @Test
    fun eachLanguageCarriesItsTag() {
        assertEquals(listOf("en", "pt-PT"), AppLanguage.entries.map { it.tag })
    }
}
