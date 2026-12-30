package org.norviq.core.data.di

import android.util.Log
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
import org.norviq.core.data.onboarding.OnboardingAnswersUploader
import org.norviq.core.data.onboarding.OnboardingAnswersUploaderImpl
import org.norviq.core.data.onboarding.OnboardingApi
import org.norviq.core.data.onboarding.OnboardingStateRepository
import org.norviq.core.data.onboarding.OnboardingStateRepositoryImpl
import org.norviq.core.data.onboarding.QuestionnaireHandover
import org.norviq.core.data.onboarding.QuestionnaireHandoverImpl
import org.norviq.core.network.TokenStore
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

    @Binds
    fun questionnaireHandover(handover: QuestionnaireHandoverImpl): QuestionnaireHandover

    /** The same instance: what is bound to a user goes with the session. */
    @Binds
    @IntoSet
    fun questionnaireHandoverObserver(handover: QuestionnaireHandoverImpl): SessionLifecycleObserver

    @Binds
    fun answersUploader(uploader: OnboardingAnswersUploaderImpl): OnboardingAnswersUploader

    /** The same instance: the end of the session calls the upload off. */
    @Binds
    @IntoSet
    fun answersUploaderObserver(uploader: OnboardingAnswersUploaderImpl): SessionLifecycleObserver

    companion object {
        @Provides
        @Singleton
        @DataScope
        fun scope(dispatchers: DispatcherProvider): CoroutineScope =
            CoroutineScope(SupervisorJob() + dispatchers.default)

        @Provides
        @Singleton
        fun answersUploaderImpl(
            repository: OnboardingStateRepository,
            store: TokenStore,
            @DataScope scope: CoroutineScope
        ): OnboardingAnswersUploaderImpl =
            OnboardingAnswersUploaderImpl(repository, store, scope) { Log.w("Onboarding", it) }

        @Provides
        fun authApi(retrofit: Retrofit): AuthApi = retrofit.create()

        @Provides
        fun onboardingApi(retrofit: Retrofit): OnboardingApi = retrofit.create()
    }
}
