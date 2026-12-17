package com.frameboost.app.domain.superboost

/**
 * Result of classifying installed/running packages against Super Boost safety rules.
 */
data class EligibilityFilterResult(
    val eligiblePackages: List<String>,
    val skippedRestartedTooOften: List<String>,
    val skippedProtectedOrSystem: List<String>,
)

/**
 * Pure, deterministic eligibility filter determining which packages Super Boost may
 * trim or force-stop while a game is running.
 */
object AppEligibilityFilter {

    const val SHIZUKU_PACKAGE_NAME: String = "moe.shizuku.privileged.api"

    fun filterEligible(
        candidates: List<AppCandidate>,
        selfPackageName: String,
        foregroundGamePackage: String?,
        userProtectedPackages: Set<String>,
        systemRoles: SystemProtectedRoles,
        sessionBlockedPackages: Set<String>,
    ): EligibilityFilterResult {
        val eligible = ArrayList<String>()
        val skippedTooOften = ArrayList<String>()
        val skippedProtected = ArrayList<String>()
        val seen = HashSet<String>(candidates.size)

        for (candidate in candidates) {
            val pkg = candidate.packageName
            if (!seen.add(pkg)) continue

            if (!PackageNameSanitizer.isValidPackageName(pkg)) {
                skippedProtected += pkg
                continue
            }
            if (!candidate.isUserInstalled || candidate.isPersistent) {
                skippedProtected += pkg
                continue
            }
            if (pkg in sessionBlockedPackages) {
                skippedTooOften += pkg
                continue
            }
            if (isAlwaysProtectedPackage(
                    packageName = pkg,
                    selfPackageName = selfPackageName,
                    foregroundGamePackage = foregroundGamePackage,
                    userProtectedPackages = userProtectedPackages,
                    systemRoles = systemRoles,
                )
            ) {
                skippedProtected += pkg
                continue
            }
            eligible += pkg
        }

        return EligibilityFilterResult(
            eligiblePackages = eligible,
            skippedRestartedTooOften = skippedTooOften,
            skippedProtectedOrSystem = skippedProtected,
        )
    }

    private fun isAlwaysProtectedPackage(
        packageName: String,
        selfPackageName: String,
        foregroundGamePackage: String?,
        userProtectedPackages: Set<String>,
        systemRoles: SystemProtectedRoles,
    ): Boolean {
        if (packageName == selfPackageName) return true
        if (packageName == SHIZUKU_PACKAGE_NAME) return true
        if (!foregroundGamePackage.isNullOrBlank() && packageName == foregroundGamePackage) return true
        if (packageName in userProtectedPackages) return true
        if (packageName == systemRoles.defaultLauncher) return true
        if (packageName in systemRoles.enabledImes) return true
        if (packageName == systemRoles.defaultDialer) return true
        if (packageName == systemRoles.defaultSms) return true
        if (packageName in systemRoles.activeAudioPackages) return true
        return false
    }
}
