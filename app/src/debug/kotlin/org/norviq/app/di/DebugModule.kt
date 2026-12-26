package org.norviq.app.di

import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import org.norviq.app.start.DebugSignIn
import org.norviq.app.start.MadeUpSignIn

@Module
@InstallIn(SingletonComponent::class)
internal interface DebugModule {
    @Binds
    fun debugSignIn(madeUp: MadeUpSignIn): DebugSignIn
}
