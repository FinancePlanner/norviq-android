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
import org.norviq.core.data.auth.AccountLinkingApi
import org.norviq.core.data.auth.AccountLinkingRepository
import org.norviq.core.data.auth.AccountLinkingRepositoryImpl
import org.norviq.core.data.auth.SessionLifecycleObserver
import org.norviq.core.data.auth.oauth.OAuthCoordinator
import org.norviq.core.data.auth.oauth.OAuthCoordinatorImpl
import org.norviq.core.data.auth.oauth.PendingFlows
import org.norviq.core.datastore.PendingOAuthFlowStore
import retrofit2.Retrofit
import retrofit2.create

/** Signing in with a provider, and linking one. */
@Module
@InstallIn(SingletonComponent::class)
internal interface OAuthModule {
    /** Needs what only the app has: an `OAuthBrowser`, and the strings named `oauthScheme` and `oauthAppClient`. */
    @Binds
    fun oauthCoordinator(coordinator: OAuthCoordinatorImpl): OAuthCoordinator

    @Binds
    fun accountLinkingRepository(repository: AccountLinkingRepositoryImpl): AccountLinkingRepository

    /** The same instance: a flow goes with the session. */
    @Binds
    @IntoSet
    @DataObserver
    fun pendingFlowsObserver(flows: PendingFlows): SessionLifecycleObserver

    companion object {
        @Provides
        @Singleton
        fun pendingFlows(store: PendingOAuthFlowStore, @DataScope scope: CoroutineScope): PendingFlows =
            PendingFlows(store, scope) { Log.w("OAuth", it) }

        @Provides
        fun accountLinkingApi(retrofit: Retrofit): AccountLinkingApi = retrofit.create()
    }
}
