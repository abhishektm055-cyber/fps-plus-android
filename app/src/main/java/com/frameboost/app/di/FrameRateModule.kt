package com.frameboost.app.di

import com.frameboost.app.data.shizuku.ShizukuFrameRateSource
import com.frameboost.app.domain.telemetry.FrameRateSource
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import javax.inject.Named
import javax.inject.Singleton

/**
 * Hilt DI bindings for [FrameRateSource] implementations.
 */
@Module
@InstallIn(SingletonComponent::class)
abstract class FrameRateModule {

    @Binds
    @Singleton
    abstract fun bindDefaultFrameRateSource(
        impl: ShizukuFrameRateSource,
    ): FrameRateSource

    @Binds
    @Singleton
    @Named(SHIZUKU_SOURCE_NAME)
    abstract fun bindShizukuFrameRateSource(
        impl: ShizukuFrameRateSource,
    ): FrameRateSource

    companion object {
        const val SHIZUKU_SOURCE_NAME: String = "shizuku"
    }
}
