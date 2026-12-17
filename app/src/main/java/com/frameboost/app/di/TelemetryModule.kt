package com.frameboost.app.di

import com.frameboost.app.data.telemetry.AndroidGameModeGateway
import com.frameboost.app.data.telemetry.AndroidLiveDeviceStatusReader
import com.frameboost.app.data.telemetry.SysfsHardwareProbe
import com.frameboost.app.domain.optimizer.HardwareTelemetryGateway
import com.frameboost.app.domain.telemetry.LiveDeviceStatusReader
import com.frameboost.app.util.DispatcherProvider
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import java.io.File
import javax.inject.Singleton

/**
 * Hilt DI module providing the sysfs-based [HardwareTelemetryGateway]
 * configured with the real Linux `/sys` root.
 */
@Module
@InstallIn(SingletonComponent::class)
object TelemetryModule {

    @Provides
    @Singleton
    fun provideSysfsHardwareProbe(
        gameModeGateway: AndroidGameModeGateway,
        dispatchers: DispatcherProvider,
    ): SysfsHardwareProbe = SysfsHardwareProbe(
        sysfsRoot = File(SysfsHardwareProbe.DEFAULT_SYSFS_ROOT),
        gameModeGateway = gameModeGateway,
        dispatchers = dispatchers,
    )

    @Provides
    @Singleton
    fun provideHardwareTelemetryGateway(
        probe: SysfsHardwareProbe,
    ): HardwareTelemetryGateway = probe

    @Provides
    @Singleton
    fun provideLiveDeviceStatusReader(
        impl: AndroidLiveDeviceStatusReader,
    ): LiveDeviceStatusReader = impl
}
