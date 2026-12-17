package com.frameboost.app.data.repository

import com.frameboost.app.data.local.preferences.SettingsDataStore
import com.frameboost.app.domain.model.AppSettings
import com.frameboost.app.domain.model.PerformanceProfile
import com.frameboost.app.domain.model.SuperBoostModePreference
import com.frameboost.app.domain.repository.SettingsRepository
import com.frameboost.app.util.DispatcherProvider
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.withContext
import javax.inject.Inject
import javax.inject.Singleton

/**
 * [SettingsRepository] implementation backed by [SettingsDataStore].
 */
@Singleton
class DataStoreSettingsRepository @Inject constructor(
    private val settingsDataStore: SettingsDataStore,
    private val dispatchers: DispatcherProvider,
) : SettingsRepository {

    override fun observeSettings(): Flow<AppSettings> = settingsDataStore.settingsFlow

    override suspend fun getSettings(): AppSettings =
        withContext(dispatchers.io) {
            settingsDataStore.getSettings()
        }

    override suspend fun setThermalThresholdCelsius(thresholdCelsius: Float) {
        withContext(dispatchers.io) {
            settingsDataStore.setThermalThresholdCelsius(thresholdCelsius)
        }
    }

    override suspend fun setAutoLowerBrightnessOnThermal(enabled: Boolean) {
        withContext(dispatchers.io) {
            settingsDataStore.setAutoLowerBrightnessOnThermal(enabled)
        }
    }

    override suspend fun setOverlayEnabled(enabled: Boolean) {
        withContext(dispatchers.io) {
            settingsDataStore.setOverlayEnabled(enabled)
        }
    }

    override suspend fun setOverlayExpandedByDefault(expanded: Boolean) {
        withContext(dispatchers.io) {
            settingsDataStore.setOverlayExpandedByDefault(expanded)
        }
    }

    override suspend fun setOnboardingCompleted(completed: Boolean) {
        withContext(dispatchers.io) {
            settingsDataStore.setOnboardingCompleted(completed)
        }
    }

    override suspend fun setAdvancedModeEnabled(enabled: Boolean) {
        withContext(dispatchers.io) {
            settingsDataStore.setAdvancedModeEnabled(enabled)
        }
    }

    override suspend fun setDefaultAnimationScale(scale: Float) {
        withContext(dispatchers.io) {
            settingsDataStore.setDefaultAnimationScale(scale)
        }
    }

    override suspend fun setSuperBoostEnabled(enabled: Boolean) {
        withContext(dispatchers.io) {
            settingsDataStore.setSuperBoostEnabled(enabled)
        }
    }

    override suspend fun setSuperBoostIntervalSeconds(seconds: Int) {
        withContext(dispatchers.io) {
            settingsDataStore.setSuperBoostIntervalSeconds(seconds)
        }
    }

    override suspend fun setSuperBoostAvailRamThresholdPercent(percent: Int) {
        withContext(dispatchers.io) {
            settingsDataStore.setSuperBoostAvailRamThresholdPercent(percent)
        }
    }

    override suspend fun setSuperBoostDeepModeWarningShown(shown: Boolean) {
        withContext(dispatchers.io) {
            settingsDataStore.setSuperBoostDeepModeWarningShown(shown)
        }
    }

    override suspend fun setSuperBoostProtectedPackages(packages: Set<String>) {
        withContext(dispatchers.io) {
            settingsDataStore.setSuperBoostProtectedPackages(packages)
        }
    }

    override suspend fun setDefaultProfile(profile: PerformanceProfile) {
        withContext(dispatchers.io) {
            settingsDataStore.setDefaultProfile(profile)
        }
    }

    override suspend fun setSuperBoostModePreference(mode: SuperBoostModePreference) {
        withContext(dispatchers.io) {
            settingsDataStore.setSuperBoostModePreference(mode)
        }
    }

    override suspend fun requestOverlayPositionReset() {
        withContext(dispatchers.io) {
            settingsDataStore.requestOverlayPositionReset()
        }
    }

    override suspend fun setOverlayMetricVisibility(
        showFps: Boolean?,
        showOnePercentLow: Boolean?,
        showFrameTime: Boolean?,
        showRam: Boolean?,
        showCpu: Boolean?,
        showGpu: Boolean?,
        showBatteryTemp: Boolean?,
        showThermalStatus: Boolean?,
    ) {
        withContext(dispatchers.io) {
            settingsDataStore.setOverlayMetricVisibility(
                showFps = showFps,
                showOnePercentLow = showOnePercentLow,
                showFrameTime = showFrameTime,
                showRam = showRam,
                showCpu = showCpu,
                showGpu = showGpu,
                showBatteryTemp = showBatteryTemp,
                showThermalStatus = showThermalStatus,
            )
        }
    }

    override suspend fun resetToDefaults() {
        withContext(dispatchers.io) {
            settingsDataStore.resetToDefaults()
        }
    }
}
