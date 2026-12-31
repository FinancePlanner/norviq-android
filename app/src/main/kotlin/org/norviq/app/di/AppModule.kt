package org.norviq.app.di

import android.app.ActivityManager
import android.content.Context
import android.content.res.Configuration
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.ProcessLifecycleOwner
import dagger.Binds
import dagger.BindsOptionalOf
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import dagger.multibindings.IntoSet
import java.io.File
import java.util.Locale
import javax.inject.Named
import javax.inject.Qualifier
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import org.norviq.app.BuildConfig
import org.norviq.app.oauth.CustomTabsOAuthBrowser
import org.norviq.app.security.BiometricDeviceAuthenticator
import org.norviq.app.start.AppData
import org.norviq.app.start.AppSignOut
import org.norviq.app.start.DebugSignIn
import org.norviq.app.start.IdentityNote
import org.norviq.app.start.SessionObservers
import org.norviq.core.analytics.AnalyticsKeys
import org.norviq.core.common.BuildType
import org.norviq.core.common.DefaultDispatcherProvider
import org.norviq.core.common.DispatcherProvider
import org.norviq.core.common.NowProvider
import org.norviq.core.common.SystemNowProvider
import org.norviq.core.data.auth.SessionEndStep
import org.norviq.core.data.auth.SignOutUseCase
import org.norviq.core.data.auth.oauth.OAuthBrowser
import org.norviq.core.data.di.UnlockPromptTitle
import org.norviq.core.data.security.DeviceAuthenticator
import org.norviq.core.datastore.SettingsRepository
import org.norviq.core.ui.R

/** The scope of work that goes on whatever screen is open, off the main thread. */
@Qualifier
internal annotation class AppScope

/**
 * The [LifecycleOwner] that is the app as a whole. Without this name, a screen that asks for one and means its own
 * would get that of the app, and nobody would notice.
 */
@Qualifier
internal annotation class ProcessLifecycle

@Module
@InstallIn(SingletonComponent::class)
internal object AppModule {
    @Provides
    @Singleton
    fun dispatchers(): DispatcherProvider = DefaultDispatcherProvider()

    @Provides
    @Singleton
    @AppScope
    fun appScope(dispatchers: DispatcherProvider): CoroutineScope =
        CoroutineScope(SupervisorJob() + dispatchers.default)

    /** The app as a whole: started while any of its screens is, and not stopped by turning the phone. */
    @Provides
    @ProcessLifecycle
    fun process(): LifecycleOwner = ProcessLifecycleOwner.get()

    @Provides
    fun now(): NowProvider = SystemNowProvider()

    @Provides
    @BuildType
    fun buildType(): String = BuildConfig.BUILD_TYPE

    @Provides
    fun analyticsKeys(): AnalyticsKeys = AnalyticsKeys(
        sentryDsn = BuildConfig.NORVIQ_SENTRY_DSN,
        postHogKey = BuildConfig.NORVIQ_POSTHOG_KEY,
        telemetryDeckAppId = BuildConfig.NORVIQ_TELEMETRYDECK_APP_ID
    )

    /** Not in a backup: on another phone the services have never heard of this user. */
    @Provides
    @Singleton
    fun identityNote(@ApplicationContext context: Context) =
        IdentityNote(File(context.noBackupFilesDir, "identified-session"))

    @Provides
    fun appData(@ApplicationContext context: Context): AppData = AppData {
        checkNotNull(context.getSystemService(ActivityManager::class.java)).clearApplicationUserData()
    }
}

/** What only the app knows of a sign-in with a provider. */
@Module
@InstallIn(SingletonComponent::class)
internal interface OAuthModule {
    /** The same instance that `MainActivity` gives its screen to. */
    @Binds
    fun browser(browser: CustomTabsOAuthBrowser): OAuthBrowser

    companion object {
        @Provides
        @Named("oauthScheme")
        fun scheme(): String = BuildConfig.OAUTH_SCHEME

        @Provides
        @Named("oauthAppClient")
        fun appClient(): String = BuildConfig.OAUTH_APP_CLIENT
    }
}

@Module
@InstallIn(SingletonComponent::class)
internal interface SecurityModule {
    /** The same instance that `MainActivity` gives its screen to. */
    @Binds
    fun deviceAuthenticator(authenticator: BiometricDeviceAuthenticator): DeviceAuthenticator

    companion object {
        /** In the language of the app. Before Android 13 the application's own context speaks the phone's. */
        @Provides
        @UnlockPromptTitle
        fun unlockPromptTitle(@ApplicationContext context: Context, settings: SettingsRepository): () -> String = {
            val language = Configuration().apply {
                setLocale(Locale.forLanguageTag(settings.settings.value.language.tag))
            }
            context.createConfigurationContext(language).getString(R.string.lock_unlock_norviq)
        }
    }
}

@Module
@InstallIn(SingletonComponent::class)
internal interface SessionModule {
    @Binds
    fun signOut(signOut: AppSignOut): SignOutUseCase

    /** The same instance that follows the session: before a sign-out it tells the observers that it is coming. */
    @Binds
    @IntoSet
    fun observersBeforeTheEnd(observers: SessionObservers): SessionEndStep
}

@Module
@InstallIn(SingletonComponent::class)
internal interface OptionalModule {
    /** The sources of the debug build have it. */
    @BindsOptionalOf
    fun debugSignIn(): DebugSignIn
}
