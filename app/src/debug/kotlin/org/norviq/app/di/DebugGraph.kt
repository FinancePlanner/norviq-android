package org.norviq.app.di

import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import javax.inject.Named
import okhttp3.OkHttpClient
import org.norviq.app.oauth.OAuthRedirectBus
import org.norviq.app.oauth.OAuthResume
import org.norviq.core.analytics.Analytics
import org.norviq.core.analytics.CrashReporter
import org.norviq.core.common.DispatcherProvider
import org.norviq.core.common.NowProvider
import org.norviq.core.data.auth.AccountLinkingRepository
import org.norviq.core.data.auth.AuthRepository
import org.norviq.core.data.auth.SessionEndStep
import org.norviq.core.data.auth.SessionLifecycleObserver
import org.norviq.core.data.auth.SessionStarter
import org.norviq.core.data.auth.SignOutUseCase
import org.norviq.core.data.auth.oauth.OAuthBrowser
import org.norviq.core.data.auth.oauth.OAuthCoordinator
import org.norviq.core.data.onboarding.OnboardingStateRepository
import org.norviq.core.data.onboarding.QuestionnaireHandover
import org.norviq.core.data.security.AppLockManager
import org.norviq.core.data.security.DeviceAuthenticator
import org.norviq.core.data.security.SecurityCodeManager
import org.norviq.core.datastore.PendingOAuthFlowStore
import org.norviq.core.datastore.SessionMonitor
import org.norviq.core.datastore.SettingsRepository
import org.norviq.core.network.DerivedCallFactories
import org.norviq.core.network.TokenStore
import retrofit2.Retrofit

/** What the app is made of, for tests that ask the running app for it. */
@EntryPoint
@InstallIn(SingletonComponent::class)
internal interface DebugGraph {
    fun dispatchers(): DispatcherProvider

    fun now(): NowProvider

    fun settings(): SettingsRepository

    fun tokenStore(): TokenStore

    fun sessionMonitor(): SessionMonitor

    fun analytics(): Analytics

    fun crashReporter(): CrashReporter

    fun client(): OkHttpClient

    fun retrofit(): Retrofit

    fun derivedCalls(): DerivedCallFactories
}

/** The same for what `:core:data` adds. */
@EntryPoint
@InstallIn(SingletonComponent::class)
internal interface DebugDataGraph {
    fun authRepository(): AuthRepository

    fun sessionStarter(): SessionStarter

    fun signOut(): SignOutUseCase

    fun onboardingState(): OnboardingStateRepository

    fun questionnaire(): QuestionnaireHandover

    fun securityCode(): SecurityCodeManager

    fun appLock(): AppLockManager

    fun deviceAuthenticator(): DeviceAuthenticator

    fun sessionObservers(): Set<@JvmSuppressWildcards SessionLifecycleObserver>

    fun sessionEndSteps(): Set<@JvmSuppressWildcards SessionEndStep>
}

/** And for a sign-in with a provider, from both. */
@EntryPoint
@InstallIn(SingletonComponent::class)
internal interface DebugOAuthGraph {
    fun pendingFlow(): PendingOAuthFlowStore

    fun coordinator(): OAuthCoordinator

    fun accountLinking(): AccountLinkingRepository

    fun browser(): OAuthBrowser

    fun redirects(): OAuthRedirectBus

    fun resume(): OAuthResume

    @Named("oauthScheme")
    fun scheme(): String

    @Named("oauthAppClient")
    fun appClient(): String
}
