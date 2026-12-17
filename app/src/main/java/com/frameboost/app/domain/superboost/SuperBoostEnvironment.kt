package com.frameboost.app.domain.superboost

/**
 * Injectable Android/Shizuku environment boundary used by [SuperBoostEngine] and
 * the protected-apps picker.
 */
interface SuperBoostEnvironment {

    /**
     * Returns `(availableRamMb, totalRamMb)`.
     */
    suspend fun readMemorySnapshot(): Pair<Int, Int>

    /**
     * Reads candidate installed/running packages with user-installed / persistent metadata.
     */
    suspend fun readCandidatePackages(): List<AppCandidate>

    /**
     * Resolves active default launcher, IMEs, dialer, SMS, and active audio/call state.
     */
    suspend fun readProtectedRoles(useShizuku: Boolean): SystemProtectedRoles

    /**
     * Returns currently running package names for anti-thrash restart detection.
     */
    suspend fun readRunningPackages(useShizuku: Boolean): Set<String>

    /**
     * Trims a package using standard non-privileged `ActivityManager.killBackgroundProcesses`.
     */
    suspend fun killStandard(packageName: String): Boolean

    /**
     * Stops a package using privileged `am force-stop` via Shizuku after sanitization.
     */
    suspend fun forceStopDeep(packageName: String): Boolean

    /**
     * Returns `true` when [packageName] appears to be a game (framework `CATEGORY_GAME`,
     * legacy `FLAG_IS_GAME`, or saved in FrameBoost's `GameProfile` database).
     */
    suspend fun isGamePackage(packageName: String?): Boolean

    /**
     * Lists user-installed launchable apps so the user can edit the protected-packages set.
     */
    suspend fun listInstalledUserApps(protectedDefaults: Set<String>): List<InstalledAppSummary>
}
