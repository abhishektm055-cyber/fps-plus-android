package com.frameboost.app.di

import com.frameboost.app.data.shizuku.AndroidShizukuGateway
import com.frameboost.app.domain.shizuku.ShellExecutor
import com.frameboost.app.domain.shizuku.ShizukuGateway
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

/**
 * Hilt DI bindings for Stage 6 Shizuku gateway and privileged shell execution.
 */
@Module
@InstallIn(SingletonComponent::class)
abstract class ShizukuModule {

    @Binds
    @Singleton
    abstract fun bindShizukuGateway(
        impl: AndroidShizukuGateway,
    ): ShizukuGateway

    @Binds
    @Singleton
    abstract fun bindShellExecutor(
        impl: AndroidShizukuGateway,
    ): ShellExecutor
}
