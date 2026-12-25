package org.norviq.core.datastore

import java.io.File
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Test
import org.junit.runner.RunWith
import org.norviq.core.common.AppEnvironment
import org.norviq.core.common.AppEnvironment.LOCAL
import org.norviq.core.common.AppEnvironment.PRODUCTION
import org.norviq.core.common.AppEnvironment.STAGING
import org.norviq.core.common.DefaultDispatcherProvider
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
