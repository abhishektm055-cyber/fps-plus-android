package com.frameboost.app.data.optimizer

import android.content.Context
import android.provider.Settings
import com.frameboost.app.domain.model.BrightnessState
import com.frameboost.app.domain.model.GameProfile
import com.frameboost.app.domain.optimizer.SystemSettingsGateway
import com.frameboost.app.util.DispatcherProvider
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.withContext
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Android [Settings.System]-backed implementation of [SystemSettingsGateway] for
 * reading, applying, and restoring display brightness safely.
 */
@Singleton
class AndroidSystemSettingsGateway @Inject constructor(
    @ApplicationContext private val context: Context,
    private val dispatchers: DispatcherProvider,
) : SystemSettingsGateway {

    override fun hasWriteSettingsPermission(): Boolean =
        try {
            Settings.System.canWrite(context)
        } catch (_: Exception) {
            false
        }

    override suspend fun getCurrentBrightness(): BrightnessState? = withContext(dispatchers.io) {
        try {
            val resolver = context.contentResolver
            val mode = Settings.System.getInt(resolver, Settings.System.SCREEN_BRIGHTNESS_MODE)
            val level = Settings.System.getInt(resolver, Settings.System.SCREEN_BRIGHTNESS)
            BrightnessState(mode = mode, level = level)
        } catch (cancellation: CancellationException) {
            throw cancellation
        } catch (_: Settings.SettingNotFoundException) {
            null
        } catch (_: SecurityException) {
            null
        } catch (_: Exception) {
            null
        }
    }

    override suspend fun applyBrightness(level: Int): Boolean = withContext(dispatchers.io) {
        if (!hasWriteSettingsPermission()) return@withContext false
        val clampedLevel = level.coerceIn(GameProfile.MIN_BRIGHTNESS, GameProfile.MAX_BRIGHTNESS)
        try {
            val resolver = context.contentResolver
            val modeUpdated = Settings.System.putInt(
                resolver,
                Settings.System.SCREEN_BRIGHTNESS_MODE,
                Settings.System.SCREEN_BRIGHTNESS_MODE_MANUAL,
            )
            val levelUpdated = Settings.System.putInt(
                resolver,
                Settings.System.SCREEN_BRIGHTNESS,
                clampedLevel,
            )
            modeUpdated && levelUpdated
        } catch (cancellation: CancellationException) {
            throw cancellation
        } catch (_: SecurityException) {
            false
        } catch (_: Exception) {
            false
        }
    }

    override suspend fun restoreBrightness(state: BrightnessState): Boolean =
        withContext(dispatchers.io) {
            if (!hasWriteSettingsPermission()) return@withContext false
            try {
                val resolver = context.contentResolver
                val levelRestored = Settings.System.putInt(
                    resolver,
                    Settings.System.SCREEN_BRIGHTNESS,
                    state.level.coerceAtLeast(GameProfile.MIN_BRIGHTNESS),
                )
                val modeRestored = Settings.System.putInt(
                    resolver,
                    Settings.System.SCREEN_BRIGHTNESS_MODE,
                    state.mode,
                )
                levelRestored && modeRestored
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (_: SecurityException) {
                false
            } catch (_: Exception) {
                false
            }
        }
}
