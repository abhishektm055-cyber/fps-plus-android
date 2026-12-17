package com.frameboost.app.di

import com.frameboost.app.data.optimizer.AndroidDeviceConditionGateway
import com.frameboost.app.data.optimizer.AndroidDndControllerGateway
import com.frameboost.app.data.optimizer.AndroidGameLauncherGateway
import com.frameboost.app.data.optimizer.AndroidInstalledGameDetector
import com.frameboost.app.data.optimizer.AndroidMemoryOptimizerGateway
import com.frameboost.app.data.optimizer.AndroidStorageInspectorGateway
import com.frameboost.app.data.optimizer.AndroidSystemSettingsGateway
import com.frameboost.app.data.optimizer.DefaultSessionOptimizerCoordinator
import com.frameboost.app.data.shizuku.ShizukuAdvancedStateRestorer
import com.frameboost.app.domain.optimizer.AdvancedStateRestorer
import com.frameboost.app.domain.optimizer.DeviceConditionGateway
import com.frameboost.app.domain.optimizer.DndControllerGateway
import com.frameboost.app.domain.optimizer.GameLauncherGateway
import com.frameboost.app.domain.optimizer.InstalledGameDetector
import com.frameboost.app.domain.optimizer.MemoryOptimizerGateway
import com.frameboost.app.domain.optimizer.SessionOptimizerCoordinator
import com.frameboost.app.domain.optimizer.StorageInspectorGateway
import com.frameboost.app.domain.optimizer.SystemSettingsGateway
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

/**
 * Hilt DI bindings for Stage 3 Android optimizer gateways, privileged rollback
 * hook, and the session optimizer coordinator.
 */
@Module
@InstallIn(SingletonComponent::class)
abstract class OptimizerModule {

    @Binds
    @Singleton
    abstract fun bindMemoryOptimizerGateway(
        impl: AndroidMemoryOptimizerGateway,
    ): MemoryOptimizerGateway

    @Binds
    @Singleton
    abstract fun bindInstalledGameDetector(
        impl: AndroidInstalledGameDetector,
    ): InstalledGameDetector

    @Binds
    @Singleton
    abstract fun bindStorageInspectorGateway(
        impl: AndroidStorageInspectorGateway,
    ): StorageInspectorGateway

    @Binds
    @Singleton
    abstract fun bindSystemSettingsGateway(
        impl: AndroidSystemSettingsGateway,
    ): SystemSettingsGateway

    @Binds
    @Singleton
    abstract fun bindDndControllerGateway(
        impl: AndroidDndControllerGateway,
    ): DndControllerGateway

    @Binds
    @Singleton
    abstract fun bindDeviceConditionGateway(
        impl: AndroidDeviceConditionGateway,
    ): DeviceConditionGateway

    @Binds
    @Singleton
    abstract fun bindAdvancedStateRestorer(
        impl: ShizukuAdvancedStateRestorer,
    ): AdvancedStateRestorer

    @Binds
    @Singleton
    abstract fun bindGameLauncherGateway(
        impl: AndroidGameLauncherGateway,
    ): GameLauncherGateway

    @Binds
    @Singleton
    abstract fun bindSessionOptimizerCoordinator(
        impl: DefaultSessionOptimizerCoordinator,
    ): SessionOptimizerCoordinator
}
