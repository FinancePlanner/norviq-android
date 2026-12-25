package org.norviq.core.analytics

import android.content.Context
import android.util.Log
import dagger.BindsOptionalOf
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import java.util.Optional
import javax.inject.Qualifier
import javax.inject.Singleton
import org.norviq.core.common.DispatcherProvider
import org.norviq.core.datastore.BuildType

/**
 * Whether a debug build reports too. Bound to nothing, it does not; `:app` may bind it to a flag that a developer
 * sets by hand.
 */
@Qualifier
annotation class AnalyticsInDebug

@Module
@InstallIn(SingletonComponent::class)
internal interface AnalyticsInDebugModule {
    @BindsOptionalOf
    @AnalyticsInDebug
    fun inDebug(): Boolean
}

/** `:app` provides the [AnalyticsKeys]. */
@Module
@InstallIn(SingletonComponent::class)
internal object AnalyticsModule {
    @Provides
    @Singleton
    fun factory(
        @ApplicationContext context: Context,
        keys: AnalyticsKeys,
        @BuildType buildType: String,
        @AnalyticsInDebug inDebug: Optional<Boolean>
    ): AnalyticsFactory = AnalyticsFactory(context, keys, buildType, inDebug.orElse(false)) { Log.w("Analytics", it) }

    @Provides
    @Singleton
    fun crashReporter(factory: AnalyticsFactory): CrashReporter = factory.crashReporter()

    @Provides
    @Singleton
    fun analytics(factory: AnalyticsFactory, crashReporter: CrashReporter, dispatchers: DispatcherProvider): Analytics =
        factory.analytics(crashReporter, dispatchers.io)
}
