package com.frameboost.app.domain.optimizer

/**
 * Lightweight descriptor of an installed launchable app or game discovered on the device.
 */
data class DetectedGameApp(
    val packageName: String,
    val displayName: String,
)

/**
 * Discovers installed games and launchable user applications via standard Android launcher queries
 * without requiring `QUERY_ALL_PACKAGES`.
 */
interface InstalledGameDetector {

    /**
     * Returns installed launchable apps flagged as games (`CATEGORY_GAME` / `FLAG_IS_GAME`).
     */
    suspend fun detectInstalledGames(): List<DetectedGameApp>

    /**
     * Returns all installed launchable third-party apps (for user-editable library add/remove).
     */
    suspend fun listAllLaunchableApps(): List<DetectedGameApp>
}
