package com.frameboost.app.data.shizuku

/**
 * Defensive parser for foreground application package names from Android 7-14 and
 * Samsung One UI `dumpsys activity activities` and `dumpsys window windows` output.
 */
object ForegroundPackageParser {

    private val ACTIVITY_COMPONENT_REGEX = Regex(
        """([a-zA-Z][a-zA-Z0-9_]*(?:\.[a-zA-Z0-9_]+)+)/[a-zA-Z0-9_.$]+""",
    )
    private val WINDOW_STANDALONE_PKG_REGEX = Regex(
        """\bu\d+\s+([a-zA-Z][a-zA-Z0-9_]*(?:\.[a-zA-Z0-9_]+)+)\s*\}""",
    )
    private val NULL_ASSIGNMENT_REGEX = Regex("""[:=]\s*null\s*$""")

    private val ACTIVITY_LINE_KEYS = listOf(
        "topResumedActivity",
        "mResumedActivity",
        "ResumedActivity",
        "mFocusedActivity",
    )

    /**
     * Parses foreground package name from `dumpsys activity activities` output.
     * Prioritizes `topResumedActivity`, then `mResumedActivity`, then `ResumedActivity`,
     * and finally legacy `mFocusedActivity`.
     */
    fun parseFromActivityActivities(dumpsysOutput: String): String? {
        if (dumpsysOutput.isBlank()) return null

        val lines = dumpsysOutput.lineSequence().map { it.trim() }.toList()
        for (key in ACTIVITY_LINE_KEYS) {
            for (line in lines) {
                if (!matchesKeyPrefix(line, key)) continue
                if (NULL_ASSIGNMENT_REGEX.containsMatchIn(line)) continue
                extractComponentPackage(line)?.let { return it }
            }
        }
        return null
    }

    /**
     * Parses foreground package name from `dumpsys window windows` output.
     * Prioritizes `mCurrentFocus` (ignoring system bars / non-app windows), falling
     * back to `mFocusedApp`.
     */
    fun parseFromWindowWindows(dumpsysOutput: String): String? {
        if (dumpsysOutput.isBlank()) return null

        val lines = dumpsysOutput.lineSequence().map { it.trim() }.toList()

        for (line in lines) {
            if (!matchesKeyPrefix(line, "mCurrentFocus")) continue
            if (NULL_ASSIGNMENT_REGEX.containsMatchIn(line)) continue
            extractWindowPackage(line)?.let { return it }
        }

        for (line in lines) {
            if (!matchesKeyPrefix(line, "mFocusedApp")) continue
            if (NULL_ASSIGNMENT_REGEX.containsMatchIn(line)) continue
            extractComponentPackage(line)?.let { return it }
        }

        return null
    }

    /**
     * Resolves the foreground package from `dumpsys activity activities` first,
     * falling back to `dumpsys window windows` when provided.
     */
    fun parse(activityOutput: String?, windowOutput: String? = null): String? {
        if (!activityOutput.isNullOrBlank()) {
            parseFromActivityActivities(activityOutput)?.let { return it }
        }
        if (!windowOutput.isNullOrBlank()) {
            parseFromWindowWindows(windowOutput)?.let { return it }
        }
        return null
    }

    private fun matchesKeyPrefix(line: String, key: String): Boolean {
        if (!line.startsWith(key)) return false
        if (line.length == key.length) return false
        val delimiter = line[key.length]
        return delimiter == '=' || delimiter == ':' || delimiter.isWhitespace()
    }

    private fun extractComponentPackage(line: String): String? =
        ACTIVITY_COMPONENT_REGEX.find(line)?.groupValues?.get(1)

    private fun extractWindowPackage(line: String): String? =
        extractComponentPackage(line)
            ?: WINDOW_STANDALONE_PKG_REGEX.find(line)?.groupValues?.get(1)
}
