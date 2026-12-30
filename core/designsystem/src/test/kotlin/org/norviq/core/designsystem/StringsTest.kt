package org.norviq.core.designsystem

import android.content.Context
import android.content.res.Configuration
import java.util.Locale
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment

@RunWith(RobolectricTestRunner::class)
class StringsTest {
    /** Lint only informs about a missing translation, and the English text would show. */
    @Test
    fun everyStringIsTranslated() {
        val english = strings("en-US")
        val portuguese = strings("pt-PT")
        assertEquals(15, english.size)
        // The name of the app is the same in every language.
        assertEquals(listOf("ds_norviq"), english.keys.filter { english[it] == portuguese[it] })
        val placeholder = Regex("%\\S*[a-z]")
        assertEquals(
            english.mapValues { (_, text) -> placeholder.findAll(text).map { it.value }.toList() },
            portuguese.mapValues { (_, text) -> placeholder.findAll(text).map { it.value }.toList() }
        )
    }

    private fun strings(tag: String): Map<String, String> {
        val context = RuntimeEnvironment.getApplication().inLanguage(tag)
        return R.string::class.java.fields.filter { it.name.startsWith("ds_") }
            .associate { it.name to context.getString(it.getInt(null)) }
    }

    private fun Context.inLanguage(tag: String): Context = createConfigurationContext(
        Configuration(resources.configuration).apply { setLocale(Locale.forLanguageTag(tag)) }
    )
}
