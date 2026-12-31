package org.norviq.core.data.di

import android.content.Context
import android.util.Log
import dagger.Binds
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import dagger.multibindings.IntoSet
import java.security.SecureRandom
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineScope
import org.norviq.core.data.auth.SessionLifecycleObserver
import org.norviq.core.data.security.AppLockManager
import org.norviq.core.data.security.AppLockManagerImpl
import org.norviq.core.data.security.BootClock
import org.norviq.core.data.security.DeviceAuthenticator
import org.norviq.core.data.security.LockState
import org.norviq.core.data.security.LockStorage
import org.norviq.core.data.security.PhoneBootClock
import org.norviq.core.data.security.SecurityCodeAttemptLimiter
import org.norviq.core.data.security.SecurityCodeAttemptLimiterImpl
import org.norviq.core.data.security.SecurityCodeManager
import org.norviq.core.data.security.SecurityCodeManagerImpl
import org.norviq.core.data.security.UnlockMethods
import org.norviq.core.datastore.AppLockPreferences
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

    @Binds
    fun appLockManager(manager: AppLockManagerImpl): AppLockManager

    /** The same instance: the lock goes with the session. */
    @Binds
    @IntoSet
    @DataObserver
    fun appLockObserver(manager: AppLockManagerImpl): SessionLifecycleObserver

    companion object {
        @Provides
        @Singleton
        fun securityCodeManagerImpl(
            store: SecureValueStore,
            @DataScope scope: CoroutineScope
        ): SecurityCodeManagerImpl = SecurityCodeManagerImpl(store, SecureRandom(), scope) { Log.w("SecurityCode", it) }

        /** One for all: the lock starts the count again, and the lock screen adds to it. */
        @Provides
        @Singleton
        fun attemptLimiter(preferences: AppLockPreferences): SecurityCodeAttemptLimiter =
            SecurityCodeAttemptLimiterImpl(preferences)

        /** One for all: it keeps the count that Android has said. */
        @Provides
        @Singleton
        fun bootClock(@ApplicationContext context: Context): BootClock = PhoneBootClock(context.contentResolver)

        @Provides
        @Singleton
        fun lockStorage(
            preferences: AppLockPreferences,
            attempts: SecurityCodeAttemptLimiter,
            clock: BootClock,
            @DataScope scope: CoroutineScope
        ): LockStorage = LockStorage(preferences, attempts, clock, scope) { Log.w("AppLock", it) }

        @Provides
        fun unlockMethods(device: DeviceAuthenticator, securityCode: SecurityCodeManager): UnlockMethods =
            UnlockMethods(device, securityCode) { Log.w("AppLock", it) }

        @Provides
        @Singleton
        fun appLockManagerImpl(
            storage: LockStorage,
            methods: UnlockMethods,
            clock: BootClock,
            @DataScope scope: CoroutineScope,
            @UnlockPromptTitle promptTitle: @JvmSuppressWildcards () -> String
        ): AppLockManagerImpl = AppLockManagerImpl(
            LockState(storage, clock::sinceBoot),
            storage,
            methods,
            scope,
            promptTitle
        ) { Log.w("AppLock", it) }
    }
}
