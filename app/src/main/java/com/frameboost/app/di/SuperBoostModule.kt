package com.frameboost.app.di

import android.content.Context
import com.frameboost.app.data.superboost.AndroidSuperBoostEnvironment
import com.frameboost.app.domain.repository.SettingsRepository
import com.frameboost.app.domain.shizuku.ShizukuGateway
import com.frameboost.app.domain.superboost.SuperBoostEngine
import com.frameboost.app.domain.superboost.SuperBoostEnvironment
import dagger.Binds
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

/**
 * Hilt DI module providing Super Boost environment bindings and session-scoped engine.
 */
@Module
@InstallIn(SingletonComponent::class)
abstract class SuperBoostModule {

    @Binds
    @Singleton
    abstract fun bindSuperBoostEnvironment(
        impl: AndroidSuperBoostEnvironment,
    ): SuperBoostEnvironment

    companion object {
        @Provides
        @Singleton
        fun provideSuperBoostEngine(
            @ApplicationContext context: Context,
            environment: SuperBoostEnvironment,
            settingsRepository: SettingsRepository,
            shizukuGateway: ShizukuGateway,
        ): SuperBoostEngine = SuperBoostEngine(
            selfPackageName = context.packageName,
            environment = environment,
            settingsProvider = { settingsRepository.getSettings() },
            shizukuStateProvider = { shizukuGateway.connectionState.value },
        )
    }
}
