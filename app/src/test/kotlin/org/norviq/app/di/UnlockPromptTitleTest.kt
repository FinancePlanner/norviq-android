package org.norviq.app.di

import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.norviq.app.FakeSettings
import org.norviq.core.common.AppLanguage
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/** That the graph has it is up to the compiler: the lock asks for it. */
@RunWith(RobolectricTestRunner::class)
class UnlockPromptTitleTest {
    private val settings = FakeSettings()

    private fun title() = SecurityModule.unlockPromptTitle(RuntimeEnvironment.getApplication(), settings)

    private fun use(language: AppLanguage) {
        settings.settings.value = settings.settings.value.copy(language = language)
    }

    /** Before Android 13 the application speaks the phone's language, whatever was chosen in the app. */
    @Test
    @Config(sdk = [30], qualifiers = "en-rUS")
    fun theTitleIsInTheLanguageOfTheAppAndNotOfThePhone() {
        use(AppLanguage.PORTUGUESE_PT)

        assertEquals("Desbloquear o Norviq", title()())
    }

    @Test
    @Config(sdk = [30], qualifiers = "pt-rPT")
    fun anEnglishAppOnAPortuguesePhoneAsksInEnglish() {
        assertEquals("Unlock Norviq", title()())
    }

    /** The lock keeps the function for as long as the process lives. */
    @Test
    fun theTitleFollowsALaterChoiceOfLanguage() {
        val title = title()
        assertEquals("Unlock Norviq", title())

        use(AppLanguage.PORTUGUESE_PT)

        assertEquals("Desbloquear o Norviq", title())
    }
}
