package org.norviq.core.datastore

import android.content.Context
import androidx.datastore.preferences.preferencesDataStoreFile
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import java.io.File
import java.util.Locale
import javax.inject.Qualifier
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import org.norviq.core.common.AppEnvironment
import org.norviq.core.common.AppLanguage
import org.norviq.core.common.DispatcherProvider
import org.norviq.core.network.EnvironmentProvider
import org.norviq.core.network.LanguageProvider
import org.norviq.core.network.TokenStore

/**
 * The build type of the app, `BuildConfig.BUILD_TYPE` in `:app`, which has to provide it. A library must not use its
 * own: that is the type it was built with, and the app may use another variant of it.
 */
@Qualifier
annotation class BuildType

private const val SESSION_KEY_ALIAS = "norviq.session"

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
            scope = CoroutineScope(SupervisorJob() + dispatchers.io),
            io = dispatchers.io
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
                scope = CoroutineScope(SupervisorJob() + dispatchers.io),
                produceFile = { context.preferencesDataStoreFile("settings") }
            )
        return DataStoreSettingsRepository(store, buildType, Locale.getDefault())
    }

    @Provides
    fun languageProvider(repository: SettingsRepository): LanguageProvider = object : LanguageProvider {
        override fun current(): AppLanguage = repository.settings.value.language
    }

    @Provides
    fun environmentProvider(repository: SettingsRepository): EnvironmentProvider = object : EnvironmentProvider {
        override fun current(): AppEnvironment = repository.settings.value.environment
    }
}
