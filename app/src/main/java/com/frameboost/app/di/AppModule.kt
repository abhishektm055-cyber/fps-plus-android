package com.frameboost.app.di

import com.frameboost.app.util.DefaultDispatcherProvider
import com.frameboost.app.util.DispatcherProvider
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

/**
 * Application-wide Hilt bindings for shared core dependencies (`AppDispatchers`).
 */
@Module
@InstallIn(SingletonComponent::class)
object AppModule {

    /**
     * Provides the singleton [DispatcherProvider] (`AppDispatchers`) implementation.
     */
    @Provides
    @Singleton
    fun provideDispatcherProvider(): DispatcherProvider = DefaultDispatcherProvider()
}
