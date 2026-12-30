package org.norviq.core.data.di

import android.os.SystemClock
import android.util.Log
import dagger.Binds
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import dagger.multibindings.IntoSet
import java.security.SecureRandom
import javax.inject.Singleton
import kotlin.time.Duration.Companion.milliseconds
import kotlinx.coroutines.CoroutineScope
import org.norviq.core.common.NowProvider
import org.norviq.core.data.auth.SessionLifecycleObserver
import org.norviq.core.data.security.AppLockManager
import org.norviq.core.data.security.AppLockManagerImpl
import org.norviq.core.data.security.DeviceAuthenticator
import org.norviq.core.data.security.LockState
import org.norviq.core.data.security.LockStorage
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

        @Provides
        @Singleton
        fun lockStorage(
            preferences: AppLockPreferences,
            attempts: SecurityCodeAttemptLimiter,
            now: NowProvider,
            @DataScope scope: CoroutineScope
        ): LockStorage = LockStorage(preferences, attempts, now, scope) { Log.w("AppLock", it) }

        @Provides
        @Singleton
        fun appLockManagerImpl(
            storage: LockStorage,
            device: DeviceAuthenticator,
            securityCode: SecurityCodeManager,
            @DataScope scope: CoroutineScope
        ): AppLockManagerImpl {
            val log: (String) -> Unit = { Log.w("AppLock", it) }
            // Not nanoTime, which stands still while the phone sleeps.
            val state = LockState(storage) { SystemClock.elapsedRealtime().milliseconds }
            return AppLockManagerImpl(state, storage, UnlockMethods(device, securityCode, log), scope, log)
        }
    }
}
