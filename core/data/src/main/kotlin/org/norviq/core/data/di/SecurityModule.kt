package org.norviq.core.data.di

import android.util.Log
import dagger.Binds
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import dagger.multibindings.IntoSet
import java.security.SecureRandom
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineScope
import org.norviq.core.data.auth.SessionLifecycleObserver
import org.norviq.core.data.security.SecurityCodeManager
import org.norviq.core.data.security.SecurityCodeManagerImpl
import org.norviq.core.datastore.SecureValueStore

/** What locks the app. */
@Module
@InstallIn(SingletonComponent::class)
internal interface SecurityModule {
    @Binds
    fun securityCodeManager(manager: SecurityCodeManagerImpl): SecurityCodeManager

    /** The same instance: the code goes with the session, and the two must take turns. */
    @Binds
    @IntoSet
    @DataObserver
    fun securityCodeObserver(manager: SecurityCodeManagerImpl): SessionLifecycleObserver

    companion object {
        @Provides
        @Singleton
        fun securityCodeManagerImpl(
            store: SecureValueStore,
            @DataScope scope: CoroutineScope
        ): SecurityCodeManagerImpl = SecurityCodeManagerImpl(store, SecureRandom(), scope) { Log.w("SecurityCode", it) }
    }
}
