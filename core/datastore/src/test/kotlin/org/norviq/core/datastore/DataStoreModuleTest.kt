package org.norviq.core.datastore

import java.io.File
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Test
import org.junit.runner.RunWith
import org.norviq.core.common.Appearance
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

    @Test
    fun settingsHaveTheDefaultsOfThisBuild() {
        val settings = DataStoreModule.settingsRepository(context, dispatchers).settings.value

        assertEquals(Appearance.SYSTEM, settings.appearance)
        assertEquals("debug", BuildConfig.BUILD_TYPE)
    }
}
