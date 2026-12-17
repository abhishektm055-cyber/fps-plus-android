package com.frameboost.app.data.telemetry

import android.app.GameManager
import android.content.Context
import android.os.Build
import androidx.annotation.RequiresApi
import com.frameboost.app.domain.model.GameModeStatus
import com.frameboost.app.domain.model.GameModeType
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Reads the platform `android.app.GameManager` game mode on Android 12 (API 31+)
 * without duplicating or overriding OEM suites.
 */
@Singleton
class AndroidGameModeGateway internal constructor(
    private val sdkInt: Int,
    private val gameModeLookup: () -> Int?,
) {
    @Inject
    constructor(
        @ApplicationContext context: Context,
    ) : this(
        sdkInt = Build.VERSION.SDK_INT,
        gameModeLookup = { queryGameManagerMode(context) },
    )

    fun readGameModeStatus(): GameModeStatus {
        if (sdkInt < Build.VERSION_CODES.S) {
            return GameModeStatus(
                mode = GameModeType.UNAVAILABLE_API_BELOW_31,
                apiSupported = false,
                detail = "Android GameManager API requires Android 12 (API 31) or higher (current API $sdkInt).",
            )
        }

        val rawMode = try {
            gameModeLookup()
        } catch (_: NoClassDefFoundError) {
            return GameModeStatus(
                mode = GameModeType.UNSUPPORTED,
                apiSupported = false,
                detail = "GameManager class unavailable on this device.",
            )
        } catch (_: LinkageError) {
            return GameModeStatus(
                mode = GameModeType.UNSUPPORTED,
                apiSupported = false,
                detail = "GameManager API linkage unavailable on this device.",
            )
        } catch (_: SecurityException) {
            return GameModeStatus(
                mode = GameModeType.UNSUPPORTED,
                apiSupported = false,
                detail = "Access to GameManager was denied by system policy.",
            )
        } catch (e: RuntimeException) {
            return GameModeStatus(
                mode = GameModeType.UNSUPPORTED,
                apiSupported = false,
                detail = "Unable to query GameManager: ${e.message ?: e::class.java.simpleName}",
            )
        }

        if (rawMode == null) {
            return GameModeStatus(
                mode = GameModeType.UNSUPPORTED,
                apiSupported = false,
                detail = "GameManager system service unavailable on this device.",
            )
        }

        val mode = mapGameMode(rawMode)
        val detail = when (mode) {
            GameModeType.UNSUPPORTED -> if (rawMode == GameManager.GAME_MODE_UNSUPPORTED) {
                "Game Mode is unsupported for this app or device."
            } else {
                "Unrecognized Android Game Mode code ($rawMode)."
            }
            GameModeType.STANDARD -> "Android Game Mode: Standard."
            GameModeType.PERFORMANCE -> "Android Game Mode: Performance."
            GameModeType.BATTERY -> "Android Game Mode: Battery."
            GameModeType.CUSTOM -> "Android Game Mode: Custom."
            GameModeType.UNAVAILABLE_API_BELOW_31 ->
                "Android GameManager API requires Android 12 (API 31) or higher."
        }
        return GameModeStatus(
            mode = mode,
            apiSupported = true,
            detail = detail,
        )
    }

    companion object {
        @RequiresApi(Build.VERSION_CODES.S)
        private fun queryGameManagerMode(context: Context): Int? {
            val gameManager = context.getSystemService(GameManager::class.java) ?: return null
            return gameManager.gameMode
        }

        internal fun mapGameMode(rawMode: Int): GameModeType = when (rawMode) {
            GameManager.GAME_MODE_UNSUPPORTED -> GameModeType.UNSUPPORTED
            GameManager.GAME_MODE_STANDARD -> GameModeType.STANDARD
            GameManager.GAME_MODE_PERFORMANCE -> GameModeType.PERFORMANCE
            GameManager.GAME_MODE_BATTERY -> GameModeType.BATTERY
            GameManager.GAME_MODE_CUSTOM -> GameModeType.CUSTOM
            else -> GameModeType.UNSUPPORTED
        }
    }
}
