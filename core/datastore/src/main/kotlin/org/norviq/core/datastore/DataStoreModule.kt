package org.norviq.core.datastore

import android.content.Context
import android.util.Log
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.preferencesDataStoreFile
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import java.io.File
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import org.norviq.core.common.AppEnvironment
import org.norviq.core.common.AppLanguage
import org.norviq.core.common.BuildType
import org.norviq.core.common.DispatcherProvider
import org.norviq.core.common.NowProvider
import org.norviq.core.network.EnvironmentProvider
import org.norviq.core.network.LanguageProvider
import org.norviq.core.network.TokenStore

private const val SESSION_KEY_ALIAS = "norviq.session"
private const val SECURITY_CODE_KEY_ALIAS = "norviq.securitycode"

/**
 * The session file, below `Context.filesDir`. The manifest's backup rules name its directory, `session/`, which
 * also takes in the temporary file DataStore writes next to it. Moving the file signs everybody out.
 */
internal const val SESSION_FILE = "session/session.bin"

@Module
@InstallIn(SingletonComponent::class)
internal object DataStoreModule {
    @Provides
    @Singleton
    fun encryptedTokenStore(@ApplicationContext context: Context, dispatchers: DispatcherProvider) =
        EncryptedTokenStore(
            file = File(context.filesDir, SESSION_FILE),
            cipher = KeystoreCipher(KeystoreKeys(SESSION_KEY_ALIAS)),
            scope = storeScope(dispatchers),
            io = dispatchers.io,
            log = ::warn
        )

    @Provides
    fun tokenStore(store: EncryptedTokenStore): TokenStore = store

    @Provides
    fun sessionMonitor(store: EncryptedTokenStore): SessionMonitor = store

    @Provides
    @Singleton
    fun settingsRepository(
        @ApplicationContext context: Context,
        dispatchers: DispatcherProvider,
        @BuildType buildType: String
    ): SettingsRepository {
        val store =
            settingsStore(
                scope = storeScope(dispatchers),
                log = ::warn,
                produceFile = { context.preferencesDataStoreFile("settings") }
            )
        return DataStoreSettingsRepository(store, buildType, systemLanguagesOf(context), ::warn)
    }

    @Provides
    @Singleton
    fun onboardingFlagsStore(
        @ApplicationContext context: Context,
        dispatchers: DispatcherProvider
    ): OnboardingFlagsStore =
        DataStoreOnboardingFlagsStore(preferencesIn(context, ONBOARDING_FLAGS, dispatchers), ::warn)

    @Provides
    @Singleton
    fun appLockPreferences(@ApplicationContext context: Context, dispatchers: DispatcherProvider): AppLockPreferences =
        DataStoreAppLockPreferences(preferencesIn(context, APP_LOCK, dispatchers), ::warn)

    @Provides
    @Singleton
    fun pendingOAuthFlowStore(
        @ApplicationContext context: Context,
        dispatchers: DispatcherProvider,
        now: NowProvider
    ): PendingOAuthFlowStore =
        DataStorePendingOAuthFlowStore(preferencesIn(context, OAUTH_PENDING, dispatchers), now, ::warn)

    @Provides
    @Singleton
    fun secureValueStore(@ApplicationContext context: Context, dispatchers: DispatcherProvider): SecureValueStore =
        SealedValueStore(
            file = sealedValuesFile(storeScope(dispatchers), ::warn) { File(context.filesDir, SECURITY_CODE_FILE) },
            cipher = KeystoreCipher(KeystoreKeys(SECURITY_CODE_KEY_ALIAS)),
            io = dispatchers.io,
            log = ::warn
        )

    @Provides
    fun languageProvider(repository: SettingsRepository): LanguageProvider = object : LanguageProvider {
        override fun current(): AppLanguage = repository.settings.value.language
    }

    @Provides
    fun environmentProvider(repository: SettingsRepository): EnvironmentProvider = object : EnvironmentProvider {
        override fun current(): AppEnvironment = repository.settings.value.environment
    }
}

private fun warn(message: String) {
    Log.w("Storage", message)
}

/** As long as the process. */
private fun storeScope(dispatchers: DispatcherProvider) = CoroutineScope(SupervisorJob() + dispatchers.io)

private fun preferencesIn(context: Context, name: String, dispatchers: DispatcherProvider): DataStore<Preferences> =
    preferencesStore(name, storeScope(dispatchers), ::warn) { context.preferencesDataStoreFile(name) }
