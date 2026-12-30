package org.norviq.core.data.di

import android.util.Log
import dagger.Binds
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import dagger.multibindings.IntoSet
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import org.norviq.core.common.DispatcherProvider
import org.norviq.core.data.auth.AuthApi
import org.norviq.core.data.auth.AuthRepository
import org.norviq.core.data.auth.AuthRepositoryImpl
import org.norviq.core.data.auth.DataObservers
import org.norviq.core.data.auth.RevokeSignIn
import org.norviq.core.data.auth.SessionEndStep
import org.norviq.core.data.auth.SessionLifecycleObserver
import org.norviq.core.data.auth.SessionStarter
import org.norviq.core.data.auth.SessionStarterImpl
import org.norviq.core.data.auth.SignInQuestionnaire
import org.norviq.core.data.onboarding.OnboardingAnswersUploader
import org.norviq.core.data.onboarding.OnboardingAnswersUploaderImpl
import org.norviq.core.data.onboarding.OnboardingApi
import org.norviq.core.data.onboarding.OnboardingStateRepository
import org.norviq.core.data.onboarding.OnboardingStateRepositoryImpl
import org.norviq.core.data.onboarding.QuestionnaireHandover
import org.norviq.core.data.onboarding.QuestionnaireHandoverImpl
import org.norviq.core.datastore.OnboardingFlagsStore
import org.norviq.core.datastore.SessionMonitor
import org.norviq.core.network.TokenStore
import retrofit2.Retrofit
import retrofit2.create

@Module
@InstallIn(SingletonComponent::class)
internal interface DataModule {
    @Binds
    fun authRepository(repository: AuthRepositoryImpl): AuthRepository

    @Binds
    fun sessionStarter(starter: SessionStarterImpl): SessionStarter

    @Binds
    @IntoSet
    fun revokeSignIn(step: RevokeSignIn): SessionEndStep

    /**
     * All that is bound as [DataObserver], here and in [SecurityModule]. An observer of this module is never bound for
     * the app by itself.
     */
    @Binds
    @IntoSet
    fun dataObservers(observers: DataObservers): SessionLifecycleObserver

    @Binds
    fun onboardingStateRepository(repository: OnboardingStateRepositoryImpl): OnboardingStateRepository

    /** The same instance: the state is forgotten when the session ends. */
    @Binds
    @IntoSet
    @DataObserver
    fun onboardingStateObserver(repository: OnboardingStateRepositoryImpl): SessionLifecycleObserver

    @Binds
    fun questionnaireHandover(handover: QuestionnaireHandoverImpl): QuestionnaireHandover

    /** The same instance: what is bound to a user goes with the session. */
    @Binds
    @IntoSet
    @DataObserver
    fun questionnaireHandoverObserver(handover: QuestionnaireHandoverImpl): SessionLifecycleObserver

    @Binds
    fun answersUploader(uploader: OnboardingAnswersUploaderImpl): OnboardingAnswersUploader

    /** The same instance: the end of the session calls the upload off. */
    @Binds
    @IntoSet
    @DataObserver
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
        @Singleton
        fun dataObserversImpl(
            monitor: SessionMonitor,
            @DataObserver observers: Set<@JvmSuppressWildcards SessionLifecycleObserver>
        ): DataObservers = DataObservers(monitor, observers) { Log.w("Session", it) }

        @Provides
        fun signInQuestionnaire(
            flags: OnboardingFlagsStore,
            handover: QuestionnaireHandover,
            uploader: OnboardingAnswersUploader
        ): SignInQuestionnaire = SignInQuestionnaire(flags, handover, uploader) { Log.w("Session", it) }

        @Provides
        fun authApi(retrofit: Retrofit): AuthApi = retrofit.create()

        @Provides
        fun onboardingApi(retrofit: Retrofit): OnboardingApi = retrofit.create()
    }
}
