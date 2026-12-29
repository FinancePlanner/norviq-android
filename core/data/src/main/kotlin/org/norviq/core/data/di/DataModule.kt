package org.norviq.core.data.di

import dagger.Binds
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import dagger.multibindings.IntoSet
import dagger.multibindings.Multibinds
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import org.norviq.core.common.DispatcherProvider
import org.norviq.core.data.auth.AuthApi
import org.norviq.core.data.auth.AuthRepository
import org.norviq.core.data.auth.AuthRepositoryImpl
import org.norviq.core.data.auth.SessionEndStep
import org.norviq.core.data.auth.SessionLifecycleObserver
import org.norviq.core.data.onboarding.OnboardingApi
import org.norviq.core.data.onboarding.OnboardingStateRepository
import org.norviq.core.data.onboarding.OnboardingStateRepositoryImpl
import retrofit2.Retrofit
import retrofit2.create

@Module
@InstallIn(SingletonComponent::class)
internal interface DataModule {
    /** May be empty, which Dagger wants to be told. */
    @Multibinds
    fun observers(): Set<SessionLifecycleObserver>

    @Multibinds
    fun endSteps(): Set<SessionEndStep>

    @Binds
    fun authRepository(repository: AuthRepositoryImpl): AuthRepository

    @Binds
    fun onboardingStateRepository(repository: OnboardingStateRepositoryImpl): OnboardingStateRepository

    /** The same instance: the state is forgotten when the session ends. */
    @Binds
    @IntoSet
    fun onboardingStateObserver(repository: OnboardingStateRepositoryImpl): SessionLifecycleObserver

    companion object {
        @Provides
        @Singleton
        @DataScope
        fun scope(dispatchers: DispatcherProvider): CoroutineScope =
            CoroutineScope(SupervisorJob() + dispatchers.default)

        @Provides
        fun authApi(retrofit: Retrofit): AuthApi = retrofit.create()

        @Provides
        fun onboardingApi(retrofit: Retrofit): OnboardingApi = retrofit.create()
    }
}
