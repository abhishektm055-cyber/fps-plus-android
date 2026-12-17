package com.frameboost.app.domain.superboost

/**
 * Strict allowlist validator for Android package names before any shell command formatting.
 */
object PackageNameSanitizer {

    private val ALLOWLIST_REGEX = Regex("^[A-Za-z0-9_.]+$")
    private const val MAX_PACKAGE_LENGTH = 256

    /**
     * Returns `true` only when [packageName] matches `^[A-Za-z0-9_.]+$`, is within
     * reasonable length bounds, contains no `..`, and starts/ends cleanly.
     */
    fun isValidPackageName(packageName: String?): Boolean {
        if (packageName.isNullOrEmpty()) return false
        if (packageName.length > MAX_PACKAGE_LENGTH) return false
        if (!ALLOWLIST_REGEX.matches(packageName)) return false
        if (packageName.contains("..")) return false
        if (packageName.startsWith('.') || packageName.endsWith('.')) return false
        return true
    }

    /**
     * Returns the validated [packageName] or `null` if it fails [ALLOWLIST_REGEX].
     */
    fun sanitizeOrNull(packageName: String?): String? =
        packageName?.takeIf(::isValidPackageName)

    /**
     * Formats an `am force-stop <pkg>` command after validating [packageName] against
     * [ALLOWLIST_REGEX], returning `null` for hostile or malformed package names.
     */
    fun buildForceStopCommand(packageName: String?): String? {
        val safePkg = sanitizeOrNull(packageName) ?: return null
        return "am force-stop $safePkg"
    }
}
