package org.norviq.core.ui

import android.content.res.Configuration
import android.content.res.Resources
import java.io.File
import java.util.Locale
import javax.xml.parsers.DocumentBuilderFactory
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.w3c.dom.Element

/**
 * The texts of sign-in and onboarding as a screen reads them: those of `strings_stage1.xml`, and those of the
 * imported file that the same screens show. Each is compared with the words of the iOS source, character for
 * character, and where iOS has none, with the words chosen for Android.
 */
@RunWith(RobolectricTestRunner::class)
class Stage1StringsTest {
    private val english = resources("en-US")
    private val portuguese = resources("pt-PT")

    /** By hand: the continue buttons, sign-in and sign-up. */
    private val byHandOfStartAndSignIn = listOf(
        R.string.continue_with_apple to "Continue with Apple",
        R.string.continue_with_google to "Continue with Google",
        R.string.lock_unlock_norviq to "Unlock Norviq",
        R.string.auth_secure_access to "Secure access",
        R.string.auth_new_account to "New account",
        R.string.auth_password to "Password",
        R.string.auth_confirm_password to "Confirm Password",
        R.string.auth_email_placeholder to "name@domain.com",
        R.string.auth_username_placeholder to "johndoe",
        R.string.auth_sign_up_email_placeholder to "john@example.com",
        R.string.auth_password_placeholder to "••••••••",
        R.string.auth_password_weak to "Weak",
        R.string.auth_password_medium to "Medium",
        R.string.auth_password_strong to "Strong",
        R.string.auth_provider_apple to "Apple",
        R.string.auth_provider_google to "Google",
        R.string.auth_provider_x to "X",
        R.string.auth_username_required to "Username is required",
        R.string.auth_email_required to "Email is required",
        R.string.auth_username_invalid to "Username must be 4-30 characters (letters, numbers, underscore)",
        R.string.auth_email_invalid to "Please enter a valid email address",
        R.string.auth_password_required to "Password is required",
        R.string.auth_password_not_strong to
            "Password must be at least 8 characters and include uppercase, lowercase, number, and symbol",
        R.string.auth_password_too_short to "Password must be at least 8 characters",
        R.string.auth_confirm_password_required to "Confirm password is required",
        R.string.auth_passwords_do_not_match to "Passwords do not match",
        R.string.auth_could_not_complete_sign_in to "Could not complete sign in. Please try again.",
        R.string.auth_could_not_sign_in_with to "Could not sign in with %1\$s. Please try again.",
        R.string.auth_could_not_log_in to "Could not log in. Please try again.",
        R.string.auth_account_created to "Account created. Please sign in.",
        R.string.auth_could_not_sign_up to "Could not sign up. Please try again.",
        R.string.auth_two_factor to "Two-factor",
        R.string.auth_mfa_destination_unknown to "your email",
        R.string.auth_mfa_code_placeholder to "123456",
        R.string.auth_resend_in to "Resend in %1\$ds",
        R.string.auth_resend_code to "Resend code",
        R.string.auth_enter_verification_code to "Enter the 6-digit verification code.",
        R.string.auth_could_not_verify_code to "Could not verify code. Please try again.",
        R.string.auth_new_code_sent to "A new code has been sent.",
        R.string.auth_could_not_resend_code to "Could not resend code right now.",
        R.string.auth_account_recovery to "Account recovery",
        R.string.auth_instructions_sent to "Instructions sent successfully.",
        R.string.auth_could_not_send_reset to "Could not send reset instructions.",
        R.string.auth_enter_code to "Enter code",
        R.string.auth_reset_code to "Reset code",
        R.string.auth_password_updated to "Password updated. Please sign in."
    )

    /** By hand: sign-in with a provider, the session, the lock, the code and the accounts. */
    private val byHandOfSessionAndSecurity = listOf(
        R.string.oauth_unable_to_start to "Could not start OAuth sign in.",
        R.string.oauth_cancelled to "OAuth sign in was cancelled.",
        R.string.oauth_invalid_callback to "OAuth callback was invalid.",
        R.string.oauth_missing_code to "OAuth callback did not return an authorization code.",
        R.string.oauth_missing_state to "OAuth callback did not return state.",
        R.string.oauth_invalid_authorization_url to "OAuth authorization URL is invalid.",
        R.string.oauth_denied to "Sign in was not completed with your provider.",
        R.string.oauth_account_exists to
            "An account with this email already exists. Sign in with your password, then connect %1\$s in Settings.",
        R.string.session_expired to "Your session expired. Please sign in again.",
        R.string.session_too_many_codes to "Too many incorrect security codes. Please sign in again.",
        R.string.lock_app_lock to "App lock",
        R.string.lock_turn_on_reason to "Turn on app lock for Norviq",
        R.string.lock_not_turned_on to "App lock was not turned on because authentication did not complete.",
        R.string.lock_needs_screen_lock to
            "App lock needs a screen lock. Set up a PIN, pattern, password or fingerprint in Android Settings first.",
        R.string.security_code_eyebrow to "Settings · Security",
        R.string.security_code_enter_six_digits to "Enter a 6-digit security code.",
        R.string.security_code_not_set_up to "Security Code is not set up.",
        R.string.security_code_incorrect to "That security code is incorrect.",
        R.string.security_code_no_salt to "Unable to create a secure Security Code salt.",
        R.string.security_code_could_not_verify to "Unable to verify Security Code.",
        R.string.security_code_confirmation_mismatch to "Security Code confirmation does not match.",
        R.string.security_code_enabled_message to "Security Code is enabled.",
        R.string.security_code_new_confirmation_mismatch to "New Security Code confirmation does not match.",
        R.string.security_code_changed to "Security Code was changed.",
        R.string.security_code_off_message to "Security Code is off.",
        R.string.security_code_could_not_update to "Unable to update Security Code.",
        R.string.accounts_load_failed to "Failed to load connected accounts.",
        R.string.accounts_provider_connected to "%1\$s connected.",
        R.string.accounts_connect_failed to "Failed to connect %1\$s."
    )

    /** By hand: the questionnaire and the paywall. */
    private val byHandOfTheQuestionnaire = listOf(
        R.string.onboarding_eyebrow_wealth_plan to "Wealth · Plan",
        R.string.onboarding_eyebrow_wealth_import to "Wealth · Import",
        R.string.onboarding_eyebrow_vigil to "Vigil",
        R.string.onboarding_log_in to "Log in",
        R.string.onboarding_terms to "Terms",
        R.string.onboarding_goal_track_everything to "Track everything in one place",
        R.string.onboarding_goal_see_where_money_goes to "See where my money actually goes",
        R.string.onboarding_goal_plan_long_term to "Plan for a long-term goal (retirement, house, FIRE)",
        R.string.onboarding_goal_save_spend_smarter to "Save more, spend smarter",
        R.string.onboarding_goal_get_serious_about_portfolio to "Get serious about my portfolio",
        R.string.onboarding_goal_just_looking to "Honestly, just having a look",
        R.string.onboarding_pain_scattered to "My investments are scattered across apps",
        R.string.onboarding_pain_mystery_spending to "I have no idea where my money goes",
        R.string.onboarding_pain_not_on_track to "I can't tell if I'm actually on track",
        R.string.onboarding_pain_spreadsheet_chore to "My spreadsheet is a chore",
        R.string.onboarding_pain_save_more_vibe to "\"Save more\" is a vibe, not a plan",
        R.string.onboarding_pain_overweight to "I might be overweight in one stock",
        R.string.onboarding_pain_forget_expenses to "I keep forgetting to log expenses",
        R.string.onboarding_holding_index_funds to "Index funds & ETFs",
        R.string.onboarding_holding_individual_stocks to "Individual stocks",
        R.string.onboarding_holding_dividend_payers to "Dividend payers",
        R.string.onboarding_holding_international to "International equities",
        R.string.onboarding_holding_bonds to "Bonds & treasuries",
        R.string.onboarding_holding_just_figuring_out to "Just figuring it out",
        R.string.onboarding_leak_dining to "Dining & takeaway",
        R.string.onboarding_leak_subscriptions to "Subscriptions",
        R.string.onboarding_leak_shopping to "Shopping",
        R.string.onboarding_leak_travel to "Travel",
        R.string.onboarding_leak_transport to "Transport",
        R.string.onboarding_leak_small_daily_spends to "Small daily spends",
        R.string.onboarding_leak_inline_dining to "dining",
        R.string.onboarding_leak_inline_subscriptions to "subscriptions",
        R.string.onboarding_leak_inline_shopping to "shopping",
        R.string.onboarding_leak_inline_travel to "travel",
        R.string.onboarding_leak_inline_transport to "transport",
        R.string.onboarding_leak_inline_small_daily_spends to "small daily spends",
        R.string.onboarding_list_separator to ", ",
        R.string.onboarding_list_and to " and ",
        R.string.onboarding_pick_1_more to "Pick 1 more",
        R.string.onboarding_pick_2_more to "Pick 2 more",
        R.string.onboarding_pick_3_more to "Pick 3 more",
        R.string.onboarding_fallback_banner to "We'll start you with three popular ones.",
        R.string.onboarding_stamp_skip to "SKIP",
        R.string.onboarding_stamp_add to "ADD",
        R.string.onboarding_blurb_aapl to "Makes the iPhone and the Mac, and sells services on top of them.",
        R.string.onboarding_blurb_msft to "Sells cloud computing (Azure) and business software.",
        R.string.onboarding_blurb_nvda to "Designs the chips used in graphics and AI computing.",
        R.string.onboarding_blurb_goog to "Runs Google Search, YouTube, Google Cloud and Android.",
        R.string.onboarding_blurb_amzn to "Runs an online store and the AWS cloud business.",
        R.string.onboarding_blurb_tsla to "Makes electric vehicles and energy storage products.",
        R.string.onboarding_blurb_vti to "A fund that holds nearly every listed US company.",
        R.string.onboarding_blurb_voo to "A fund that tracks the S&P 500 index.",
        R.string.onboarding_tag_tech to "Tech",
        R.string.onboarding_tag_mega_cap to "Mega-cap",
        R.string.onboarding_tag_semis to "Semis",
        R.string.onboarding_tag_e_com to "E-com",
        R.string.onboarding_tag_auto to "Auto",
        R.string.onboarding_tag_energy to "Energy",
        R.string.onboarding_tag_etf to "ETF",
        R.string.onboarding_tag_diversified to "Diversified",
        R.string.onboarding_tag_index to "Index",
        R.string.onboarding_sample_note to
            "A sample built from what you picked. Your own figures appear once you add your holdings.",
        R.string.onboarding_where_you_watch to "Where you want to watch",
        R.string.onboarding_flagged to
            "You flagged %1\$s. Norviq tracks these against a monthly budget once you log or import your expenses.",
        R.string.onboarding_save_starter_plan to "Save my starter plan",
        R.string.onboarding_share_text to "My Norviq starter plan: %1\$s.",
        R.string.onboarding_share_text_empty to "My Norviq starter plan.",
        R.string.onboarding_benefit_sync to "Sync across all your devices",
        R.string.onboarding_benefit_live_prices to "Live prices and daily updates",
        R.string.onboarding_benefit_encryption to "Bank-level encryption, no broker linking required",
        R.string.onboarding_subscriptions_later to "Subscriptions arrive in a later build.",
        R.string.onboarding_simulate_purchase to "Simulate purchase"
    )

    /** By hand: the import menu. */
    private val byHandOfTheImport = listOf(
        R.string.import_stocks to "Import Stocks",
        R.string.import_stocks_subtitle to "Connect accounts or upload CSVs",
        R.string.import_crypto_subtitle to "Track coins on your watchlist",
        R.string.import_expenses to "Import Expenses",
        R.string.import_expenses_subtitle to "Track your spending and budget",
        R.string.import_set_up_expenses_next to "Set up expenses next",
        R.string.import_set_up_stocks_next to "Set up stocks next"
    )

    /** From the iOS catalog, by the name that the import gave. */
    private val fromTheCatalog = listOf(
        R.string.unlock_to_continue to "Unlock to continue",
        R.string.unlock to "Unlock",
        R.string.security_code to "Security Code",
        R.string.unlock_with_security_code to "Unlock with Security Code",
        R.string.sign_out to "Sign Out",
        R.string.session_recovery_needed to "Session Recovery Needed",
        R.string.ok to "OK",
        R.string.welcome_back to "Welcome back",
        R.string.review_your_portfolio_budgets_and_financial_insights_9d5d1e to
            "Review your portfolio, budgets, and financial insights securely.",
        R.string.email_address to "Email Address",
        R.string.show_password to "Show password",
        R.string.hide_password to "Hide password",
        R.string.forgot_password to "Forgot Password?",
        R.string.sign_in_ada2e9 to "Sign in",
        R.string.no_account_sign_up_instead to "No account? Sign up instead",
        R.string.close to "Close",
        R.string.close_sign_up to "Close sign up",
        R.string.create_your_account to "Create your account",
        R.string.bring_your_portfolio_and_budgets_together_in_one_secu_f6449c to
            "Bring your portfolio and budgets together in one secure place.",
        R.string.username to "Username",
        R.string.show_confirm_password to "Show confirm password",
        R.string.hide_confirm_password to "Hide confirm password",
        R.string.date_of_birth to "DATE OF BIRTH",
        R.string.sign_up to "Sign up",
        R.string.already_have_an_account to "Already have an account?",
        R.string.log_in_instead to "Log in instead",
        R.string.date_of_birth_133160 to "Date of Birth",
        R.string.select_date to "Select Date",
        R.string.done to "Done",
        R.string.password_strength_arg to "Password strength: %1\$s",
        R.string.or to "OR",
        R.string.continue_with_x to "Continue with X",
        R.string.privacy_policy to "Privacy Policy",
        R.string.environment to "Environment",
        R.string.s_2026_norviq to "© 2026 Norviq",
        R.string.switch_from_arg_to to "Switch from %1\$s to",
        R.string.back to "Back",
        R.string.back_to_sign_in_4da821 to "Back to sign in",
        R.string.reset_password to "Reset Password",
        R.string.enter_the_email_address_associated_with_your_account_93d524 to
            "Enter the email address associated with your account and we'll send a code to reset your password.",
        R.string.new_password to "New Password",
        R.string.sending to "Sending...",
        R.string.send_reset_link to "Send Reset Link",
        R.string.back_to_sign_in to "Back to Sign In",
        R.string.secure_norviq_protection to "SECURE NORVIQ PROTECTION",
        R.string.two_factor_verification to "Two-Factor Verification",
        R.string.enter_the_6_digit_code_sent_to_arg to "Enter the 6-digit code sent to %1\$s.",
        R.string.verifying to "Verifying...",
        R.string.verify_and_sign_in to "Verify and Sign In",
        R.string.security to "Security",
        R.string.not_connected to "Not connected",
        R.string.connected to "Connected",
        R.string.connect to "Connect",
        R.string.on to "On",
        R.string.off to "Off",
        R.string.loading_connected_accounts to "Loading connected accounts...",
        R.string.six_digit_fallback_when_biometrics_are_unavailable to
            "Six-digit fallback when biometrics are unavailable",
        R.string.security_code_is_enabled to "Security Code is enabled",
        R.string.security_code_is_off to "Security Code is off",
        R.string.use_a_6_digit_code_to_unlock_norviq_when_face_id_or_d_382375 to
            "Use a 6-digit code to unlock Norviq when fingerprint, face or screen lock is unavailable.",
        R.string.new_6_digit_code to "New 6-digit code",
        R.string.confirm_code to "Confirm code",
        R.string.turn_on_security_code to "Turn On Security Code",
        R.string.set_up to "Set Up",
        R.string.current_code to "Current code",
        R.string.confirm_new_code to "Confirm new code",
        R.string.change_security_code to "Change Security Code",
        R.string.change to "Change",
        R.string.turn_off_security_code to "Turn Off Security Code",
        R.string.remove to "Remove",
        R.string.wealth to "Wealth",
        R.string.clarity_in_every_position to "Clarity in Every Position.",
        R.string.professional_stock_planning_and_portfolio_intelligenc_ad7568 to
            "Professional stock planning and portfolio intelligence for disciplined investors.",
        R.string.get_started to "Get started",
        R.string.already_have_an_account_log_in to "Already have an account? Log in",
        R.string.by_continuing_you_agree_to_our_terms_and_privacy_policy to
            "By continuing, you agree to our Terms and Privacy Policy.",
        R.string.what_brings_you_to_norviq to "What brings you to Norviq?",
        R.string.well_tailor_what_you_see_next to "We'll tailor what you see next.",
        R.string.s_continue to "Continue",
        R.string.whats_been_getting_in_the_way to "What's been getting in the way?",
        R.string.pick_all_that_apply to "Pick all that apply.",
        R.string.what_do_you_currently_invest_in to "What do you currently invest in?",
        R.string.pick_all_that_apply_well_tailor_your_sample to "Pick all that apply. We'll tailor your sample.",
        R.string.spending to "Spending",
        R.string.where_does_your_money_tend_to_leak to "Where does your money tend to leak?",
        R.string.pick_3_to_start_your_sample_portfolio to "Pick 3 to start your sample portfolio.",
        R.string.swipe_right_to_add_left_to_skip to "Swipe right to add. Left to skip.",
        R.string.skip to "Skip",
        R.string.add to "Add",
        R.string.heres_your_starter_plan to "Here's your starter plan.",
        R.string.your_starter_portfolio to "Your starter portfolio",
        R.string.share_this_plan to "Share this plan",
        R.string.my_norviq_starter_plan to "My Norviq starter plan",
        R.string.saving_these_to_your_account to "Saving these to your account →",
        R.string.save_your_starter_plan to "Save your starter plan.",
        R.string.create_a_free_account_to_keep_what_you_just_made to
            "Create a free account to keep what you just made.",
        R.string.your_free_account_gets_you to "Your free account gets you",
        R.string.continue_with_email to "Continue with email",
        R.string.close_email_sign_up to "Close email sign-up",
        R.string.norviq_pro to "Norviq Pro",
        R.string.continue_with_limited_norviq to "Continue with limited Norviq",
        R.string.welcome_to_norviq to "Welcome to Norviq",
        R.string.how_would_you_like_to_start_building_your_workspace to
            "How would you like to start building your workspace?",
        R.string.add_crypto to "Add Crypto",
        R.string.skip_for_now to "Skip for Now",
        R.string.all_set to "All Set!",
        R.string.your_data_has_been_imported_you_can_now_explore_your_ba181d to
            "Your data has been imported. You can now explore your workspace insights.",
        R.string.go_to_home to "Go to Home"
    )

    private val byHand = byHandOfStartAndSignIn + byHandOfSessionAndSecurity + byHandOfTheQuestionnaire +
        byHandOfTheImport

    @Test
    fun theTextsReadAsOnIos() {
        for ((id, expected) in byHand + fromTheCatalog) {
            assertEquals(english.getResourceEntryName(id), expected, english.getString(id))
        }
    }

    /**
     * The only texts written by hand that have Portuguese words: the title of the device prompt, chosen for
     * Android, and the two words that a screen looks for in the Portuguese sentences. "Back" is in the imported
     * file.
     */
    @Test
    fun thePortugueseTexts() {
        assertEquals("Desbloquear o Norviq", portuguese.getString(R.string.lock_unlock_norviq))
        assertEquals("Termos", portuguese.getString(R.string.onboarding_terms))
        assertEquals("Entrar", portuguese.getString(R.string.onboarding_log_in))
        assertEquals("Voltar", portuguese.getString(R.string.back))
        assertEquals(
            setOf("lock_unlock_norviq", "onboarding_terms", "onboarding_log_in"),
            written(BY_HAND_PORTUGUESE).keys
        )
    }

    /** A new text goes into a table above, with its words. */
    @Test
    fun everyTextWrittenByHandIsComparedAbove() {
        assertEquals(written(BY_HAND).keys, byHand.map { english.getResourceEntryName(it.first) }.toSet())
    }

    @Test
    fun noTextIsEmptyAndOnlyTheJoinersHaveSpacesAtTheEnds() {
        val joiners = setOf(R.string.onboarding_list_separator, R.string.onboarding_list_and)
        for ((id, _) in byHand) {
            val text = english.getString(id)
            val name = english.getResourceEntryName(id)
            assertFalse(name, text.isBlank())
            assertEquals(name, id in joiners, text != text.trim())
        }
    }

    /** A screen text is written once: not by hand if the import has it, under whatever name. */
    @Test
    fun nothingIsInBothFiles() {
        assertEquals(emptySet<String>(), written(BY_HAND).keys intersect written(IMPORTED).keys)
        assertEquals(emptySet<String>(), written(BY_HAND).values.toSet() intersect written(IMPORTED).values.toSet())
    }

    @Test
    fun everyTextWithArgumentsTakesThem() {
        assertEquals(
            "Could not sign in with Google. Please try again.",
            english.getString(R.string.auth_could_not_sign_in_with, "Google")
        )
        assertEquals("Resend in 27s", english.getString(R.string.auth_resend_in, 27))
        assertEquals(
            "An account with this email already exists. Sign in with your password, then connect Apple in Settings.",
            english.getString(R.string.oauth_account_exists, "Apple")
        )
        assertEquals("Google connected.", english.getString(R.string.accounts_provider_connected, "Google"))
        assertEquals("Failed to connect X.", english.getString(R.string.accounts_connect_failed, "X"))
        assertEquals(
            "You flagged dining and travel. Norviq tracks these against a monthly budget once you log or " +
                "import your expenses.",
            english.getString(R.string.onboarding_flagged, "dining and travel")
        )
        assertEquals(
            "My Norviq starter plan: VTI 50.0%, AAPL 50.0%.",
            english.getString(R.string.onboarding_share_text, "VTI 50.0%, AAPL 50.0%")
        )
        assertEquals("Password strength: Weak", english.getString(R.string.password_strength_arg, "Weak"))
        assertEquals(
            "Enter the 6-digit code sent to your email.",
            english.getString(
                R.string.enter_the_6_digit_code_sent_to_arg,
                english.getString(R.string.auth_mfa_destination_unknown)
            )
        )
        assertEquals("Switch from Staging to", english.getString(R.string.switch_from_arg_to, "Staging"))
    }

    @Test
    fun theSentenceAboutLeaksIsBuiltFromItsParts() {
        val sentence = english.getString(R.string.onboarding_leak_inline_dining) +
            english.getString(R.string.onboarding_list_separator) +
            english.getString(R.string.onboarding_leak_inline_subscriptions) +
            english.getString(R.string.onboarding_list_and) +
            english.getString(R.string.onboarding_leak_inline_travel)

        assertEquals("dining, subscriptions and travel", sentence)
    }

    /** The words that a screen looks for in a sentence, to make them a link or bold. */
    @Test
    fun theLinksAreInTheirSentences() {
        for ((language, texts) in listOf("English" to english, "Portuguese" to portuguese)) {
            val legal = texts.getString(R.string.by_continuing_you_agree_to_our_terms_and_privacy_policy)
            assertEquals("$language terms", true, texts.getString(R.string.onboarding_terms) in legal)
            assertEquals("$language privacy", true, texts.getString(R.string.privacy_policy) in legal)
            val account = texts.getString(R.string.already_have_an_account_log_in)
            assertEquals("$language log in", true, account.endsWith(texts.getString(R.string.onboarding_log_in)))
        }
    }

    /** iOS removed the emoji from these, and they have no long dash. */
    @Test
    fun testOptionTitlesCarryNoEmojiOrEmDash() {
        val prefixes = listOf("goal", "pain", "holding", "leak", "blurb", "benefit").map { "onboarding_${it}_" }
        val options = byHand.filter { (id, _) ->
            prefixes.any { english.getResourceEntryName(id).startsWith(it) }
        }
        assertEquals(42, options.size)
        for ((id, _) in options) {
            val text = english.getString(id)
            val isPlain = text.codePoints().allMatch {
                Character.getType(it) != Character.OTHER_SYMBOL.toInt() && it < FIRST_SUPPLEMENTARY && it != EM_DASH
            }
            assertEquals(text, true, isPlain)
        }
    }

    /** A translation with other arguments than the English throws on a Portuguese phone only. */
    @Test
    fun englishAndPortugueseTakeTheSameArguments() {
        for (name in written(BY_HAND).keys + written(IMPORTED).keys) {
            val id = R.string::class.java.getField(name).getInt(null)
            assertEquals(name, arguments(english.getString(id)), arguments(portuguese.getString(id)))
        }
    }

    private fun arguments(text: String): List<String> = ARGUMENT.findAll(text).map { it.value }.sorted().toList()

    /** The `<string>` elements of a file of `src/main/res`, by name. */
    private fun written(file: String): Map<String, String> {
        val elements = DocumentBuilderFactory.newInstance().newDocumentBuilder()
            .parse(File("src/main/res", file))
            .getElementsByTagName("string")
        return (0 until elements.length).map { elements.item(it) as Element }
            .associate { it.getAttribute("name") to it.textContent }
    }

    private fun resources(tag: String): Resources {
        val context = RuntimeEnvironment.getApplication()
        val configuration = Configuration(context.resources.configuration)
        configuration.setLocale(Locale.forLanguageTag(tag))
        return context.createConfigurationContext(configuration).resources
    }

    private companion object {
        const val BY_HAND = "values/strings_stage1.xml"
        const val BY_HAND_PORTUGUESE = "values-pt-rPT/strings_stage1.xml"
        const val IMPORTED = "values/strings.xml"
        const val EM_DASH = 0x2014
        const val FIRST_SUPPLEMENTARY = 0x10000
        val ARGUMENT = Regex("""%\d+\$[sd]""")
    }
}
