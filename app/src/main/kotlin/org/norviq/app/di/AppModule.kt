package org.norviq.app.di

import android.app.ActivityManager
import android.content.Context
import dagger.BindsOptionalOf
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import java.io.File
import javax.inject.Qualifier
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import org.norviq.app.BuildConfig
import org.norviq.app.start.AppData
import org.norviq.app.start.DebugSignIn
import org.norviq.app.start.IdentityNote
import org.norviq.core.analytics.AnalyticsKeys
import org.norviq.core.common.BuildType
import org.norviq.core.common.DefaultDispatcherProvider
import org.norviq.core.common.DispatcherProvider
import org.norviq.core.common.NowProvider
import org.norviq.core.common.SystemNowProvider

/** The scope of work that goes on whatever screen is open, off the main thread. */
@Qualifier
internal annotation class AppScope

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

@Module
@InstallIn(SingletonComponent::class)
internal interface OptionalModule {
    /** The sources of the debug build have it. */
    @BindsOptionalOf
    fun debugSignIn(): DebugSignIn
}
