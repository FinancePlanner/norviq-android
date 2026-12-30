package org.norviq.core.datastore

import java.io.File
import java.time.Instant
import kotlin.time.Duration.Companion.hours
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.norviq.core.common.AppEnvironment
import org.norviq.core.common.AppEnvironment.LOCAL
import org.norviq.core.common.AppEnvironment.PRODUCTION
import org.norviq.core.common.AppEnvironment.STAGING
import org.norviq.core.common.DefaultDispatcherProvider
import org.norviq.core.model.auth.OAuthProvider
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment

@RunWith(RobolectricTestRunner::class)
class DataStoreModuleTest {
    private val context = RuntimeEnvironment.getApplication()
    private val dispatchers = DefaultDispatcherProvider()

    @Test
    fun sessionFileIsWhereTheBackupRulesLookForIt() {
        val file = File(context.filesDir, "session/session.bin")
        checkNotNull(file.parentFile).mkdirs()
        file.writeText("sealed")
        val store = DataStoreModule.encryptedTokenStore(context, dispatchers)

        // Signing out needs no Keystore, which Robolectric does not have.
        runBlocking { DataStoreModule.tokenStore(store).clear() }

        assertEquals(0, file.length())
        assertSame(store.state, DataStoreModule.sessionMonitor(store).state)
        assertEquals(SessionState.SignedOut, store.state.value)
    }

    @Test
    fun securityCodeFileIsWhereItWasTheLastTime() {
        val file = File(context.filesDir, "security_code.bin")
        file.writeText("""{"app_security_code_hash":[1,2,3]}""")
        val store = DataStoreModule.secureValueStore(context, dispatchers)

        // Removing needs no Keystore, which Robolectric does not have.
        runBlocking { store.remove("app_security_code_hash") }

        assertEquals("{}", file.readText())
    }

    /** Another name of a file or of a key would lose what is saved. */
    @Test
    fun preferencesAreWhereTheyWereTheLastTime() {
        runBlocking {
            DataStoreModule.onboardingFlagsStore(context, dispatchers).run {
                markInitialImportCompleted("user-1")
                markQuestionnaireCompleted("user-1")
                markQuestionnaireRequired("user-2")
                markPendingSignup("user@example.com")
            }
            DataStoreModule.appLockPreferences(context, dispatchers).run {
                setBiometricLockEnabled(false)
                setBackgroundedAt(TimeOfLeaving(bootCount = 7, sinceBoot = 1.hours))
                addFailedCodeAttempt()
            }
            DataStoreModule.pendingOAuthFlowStore(context, dispatchers) { Instant.EPOCH }.save(
                PendingOAuthFlow("flow-1", OAuthProvider.X, "https://x/cb", PendingOAuthFlow.Purpose.LINK, 0)
            )
        }

        val keys =
            mapOf(
                "onboarding_flags" to listOf(
                    "initial_stock_import_user_ids",
                    "onboarding_questionnaire_completed_user_ids",
                    "onboarding_questionnaire_required_user_ids",
                    "pending_onboarding_signup_emails"
                ),
                "app_lock" to listOf(
                    "use_biometric_lock",
                    "app_lock_left_boot_count",
                    "app_lock_left_since_boot_millis",
                    "app_lock_failed_code_attempts"
                ),
                "oauth_pending" to listOf("flow")
            )
        keys.forEach { (name, expected) ->
            val saved = File(context.filesDir, "datastore/$name.preferences_pb").readText()
            expected.forEach { assertTrue("$name: $it", it in saved) }
        }
    }

    /** The environment once LOCAL and then STAGING is chosen, in an app of [buildType]. */
    private fun environmentsOf(buildType: String): List<AppEnvironment> = runBlocking {
        // One for each test: DataStore allows no second one on the same file.
        val repository = DataStoreModule.settingsRepository(context, dispatchers, buildType)
        val environments = DataStoreModule.environmentProvider(repository)
        listOf(LOCAL, STAGING).map {
            repository.setEnvironment(it)
            environments.current()
        }
    }

    @Test
    fun debugAppUsesTheEnvironmentsOfADebugBuild() = assertEquals(listOf(LOCAL, STAGING), environmentsOf("debug"))

    @Test
    fun betaAppUsesTheEnvironmentsOfABetaBuild() = assertEquals(listOf(PRODUCTION, STAGING), environmentsOf("beta"))

    @Test
    fun releaseAppUsesProductionOnly() = assertEquals(listOf(PRODUCTION, PRODUCTION), environmentsOf("release"))
}
