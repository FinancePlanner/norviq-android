package org.norviq.core.ui

import android.content.res.Configuration
import android.content.res.Resources
import java.util.Locale
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment

/**
 * What `tools/strings/import_xcstrings.py` wrote, read back as a screen reads it. A wrong escape shows
 * on screen, not in lint, so these are the texts that are easy to get wrong.
 */
@RunWith(RobolectricTestRunner::class)
class ImportedStringsTest {
    private val english = resources("en-US")
    private val portuguese = resources("pt-PT")

    @Test
    fun edgeSpacesAndLineBreaksSurvive() {
        assertEquals(" a month", english.getString(R.string.a_month))
        assertEquals("Ask: ", english.getString(R.string.ask_f03f6a))
        // Not translated in iOS, so the English text shows.
        assertEquals("Show: ", portuguese.getString(R.string.show_e476f1))
        assertEquals(
            "Subscribe to unlock this view.\nFree trial available.",
            english.getString(R.string.subscribe_to_unlock_this_view_free_trial_available)
        )
        assertEquals(
            "Subscreva para desbloquear esta visualização.\nTeste gratuito disponível.",
            portuguese.getString(R.string.subscribe_to_unlock_this_view_free_trial_available)
        )
    }

    @Test
    fun doubledSpacesSurviveAndArgumentsLandInOrder() {
        assertEquals(
            "vs official 2.0%  •  +0.10pp",
            english.getString(R.string.vs_official_arg_percent_arg_arg_pp, "2.0", "+", "0.10")
        )
        assertEquals("12% / 40% target", english.getString(R.string.arg_percent_arg_percent_target, "12", "40"))
    }

    @Test
    fun quotesApostrophesAndXmlCharactersAreLiteral() {
        assertEquals(
            "claude mcp add --transport http norviq URL --header \"Authorization: Bearer nvq_pat_…\"",
            english.getString(R.string.claude_mcp_add_transport_http_norviq_arg_header_autho_bf1dac, "URL")
        )
        assertEquals("norviq:~$ status --protocol mcp", english.getString(R.string.norviq_status_protocol_mcp))
        assertEquals("Ana's plan", english.getString(R.string.arg_s_plan, "Ana"))
        assertEquals("Plano de Ana", portuguese.getString(R.string.arg_s_plan, "Ana"))
        assertEquals("Can't be negative.", english.getString(R.string.cant_be_negative))
        assertEquals("S&P 500 above its average", english.getString(R.string.s_p_500_above_its_average))
        assertEquals("P&L NÃO REALIZADO", portuguese.getString(R.string.unrealized_p_l))
        assertEquals(
            "Os tokens de acesso pessoal dão acesso limitado e revogável. Faça a gestão na aplicação web, " +
                "em Definições > Ligar o seu assistente de IA.",
            portuguese.getString(R.string.personal_access_tokens_grant_scoped_revocable_access_0f643d)
        )
    }

    @Test
    fun aPercentIsOneSignWithAndWithoutArguments() {
        assertEquals("% Conta", portuguese.getString(R.string.percent_acct))
        assertEquals("Os pilares devem totalizar 100%", portuguese.getString(R.string.pillars_must_total_100_percent))
        assertEquals("Effective annual rate (%)", english.getString(R.string.effective_annual_rate_percent))
        assertEquals("40% of income", english.getString(R.string.arg_percent_of_income, 40))
        assertEquals("40% de renda", portuguese.getString(R.string.arg_percent_of_income, 40))
        assertEquals("Target %", portuguese.getString(R.string.target_percent))
    }

    @Test
    fun pluralsFollowTheCountAndTheLanguage() {
        assertEquals("1 page", english.pages(1))
        assertEquals("2 pages", english.pages(2))
        assertEquals("1 página", portuguese.pages(1))
        assertEquals("2 páginas", portuguese.pages(2))
        assertEquals("1000000 páginas", portuguese.pages(1_000_000))
        assertEquals("Following 1 pilot", english.getQuantityString(R.plurals.following_arg_pilot, 1, 1))
        assertEquals("Segue 3 pilotos", portuguese.getQuantityString(R.plurals.following_arg_pilot, 3, 3))
    }

    /** A plural without "other" passes lint in English and throws here. */
    @Test
    fun everyPluralHasATextForTwo() {
        val plurals = R.plurals::class.java.fields.map { it.getInt(null) }
        assertTrue(plurals.size >= 5)
        for (resources in listOf(english, portuguese)) {
            for (id in plurals) {
                assertTrue(resources.getQuantityString(id, 2, 2, 2, 2).isNotBlank())
            }
        }
    }

    @Test
    fun overridesReplaceWhatOnlyAppleHas() {
        assertEquals("Fingerprint or face", english.getString(R.string.face_id))
        assertEquals("Impressão digital ou rosto", portuguese.getString(R.string.face_id))
        assertEquals("Rate Norviq on Google Play", english.getString(R.string.rate_norviq_on_the_app_store))
        assertEquals("Avaliar o Norviq no Google Play", portuguese.getString(R.string.rate_norviq_on_the_app_store))
    }

    @Test
    fun overridesDropTheMarkup() {
        assertEquals("Already have an account? Log in", english.getString(R.string.already_have_an_account_log_in))
        assertEquals("Já tem uma conta? Entrar", portuguese.getString(R.string.already_have_an_account_log_in))
        assertEquals(
            "A partir da sua conta IBKR, envie um email para reportingintegration@interactivebrokers.com " +
                "a pedir a ativação do feed Norviq Web Service.",
            portuguese.getString(R.string.from_your_ibkr_account_email_reportingintegration_int_5f5a4e)
        )
    }

    private fun Resources.pages(count: Int): String = getQuantityString(R.plurals.arg_pages, count, count)

    private fun resources(tag: String): Resources {
        val context = RuntimeEnvironment.getApplication()
        val configuration = Configuration(context.resources.configuration)
        configuration.setLocale(Locale.forLanguageTag(tag))
        return context.createConfigurationContext(configuration).resources
    }
}
