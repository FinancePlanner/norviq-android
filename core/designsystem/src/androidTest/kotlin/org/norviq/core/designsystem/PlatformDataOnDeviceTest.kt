package org.norviq.core.designsystem

import android.content.res.Configuration
import androidx.test.platform.app.InstrumentationRegistry
import java.util.Locale
import org.junit.Assert.assertEquals
import org.junit.Test
import org.norviq.core.common.format.MoneyFixture

/** Currency symbols, decimals and resource matching come from the phone's Android, which no JVM test shows. */
class PlatformDataOnDeviceTest {
    @Test
    fun sharedFixture() = assertAllPass(rows = 20, MoneyFixture.shared())

    @Test
    fun iosFixture() = assertAllPass(rows = 64, MoneyFixture.fromIos())

    private fun assertAllPass(rows: Int, fixtures: List<MoneyFixture>) {
        assertEquals(rows, fixtures.size)
        assertEquals(emptyList<String>(), fixtures.mapNotNull { it.mismatch() })
    }

    @Test
    fun languageOfTheStringsOnScreen() {
        val languages = listOf("en-US", "pt-PT", "pt-BR", "fr-FR").associateWith(::languageOnADeviceSetTo)
        assertEquals(mapOf("en-US" to "en", "pt-PT" to "pt-PT", "pt-BR" to "pt-PT", "fr-FR" to "en"), languages)
    }

    private fun languageOnADeviceSetTo(tag: String): String {
        val context = InstrumentationRegistry.getInstrumentation().context
        val configuration = Configuration(context.resources.configuration).apply {
            setLocale(Locale.forLanguageTag(tag))
        }
        return context.createConfigurationContext(configuration).getString(R.string.ds_language)
    }
}
