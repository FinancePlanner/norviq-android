package org.norviq.core.ui

import android.content.Context
import android.content.res.Configuration
import java.util.Locale
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment

@RunWith(RobolectricTestRunner::class)
class UiTextTest {
    private val context: Context = RuntimeEnvironment.getApplication()

    @Test
    fun aResourceIsFilledWithItsArguments() {
        assertEquals("Ana's plan", UiText.Res(R.string.arg_s_plan, listOf("Ana")).resolve(context))
        assertEquals("12% / 40% target", percentages().resolve(context))
    }

    @Test
    fun aResourceFollowsTheLanguageOfTheContext() {
        val portuguese = context.createConfigurationContext(
            Configuration(context.resources.configuration).apply { setLocale(Locale.forLanguageTag("pt-PT")) }
        )

        assertEquals("Plano de Ana", UiText.Res(R.string.arg_s_plan, listOf("Ana")).resolve(portuguese))
        assertEquals("Voltar", UiText.Res(R.string.back).resolve(portuguese))
    }

    /** Without arguments nothing is formatted, so a percent sign stays one. */
    @Test
    fun aResourceWithoutArgumentsIsTakenAsItIs() {
        assertEquals("Effective annual rate (%)", UiText.Res(R.string.effective_annual_rate_percent).resolve(context))
    }

    @Test
    fun aTextOfTheServerIsShownAsItIs() {
        assertEquals("No 100% sure %s", UiText.Raw("No 100% sure %s").resolve(context))
    }

    private fun percentages() = UiText.Res(R.string.arg_percent_arg_percent_target, listOf("12", "40"))
}
