package com.frameboost.app.data.superboost

/**
 * Pure parser extracting packages actively playing audio or holding communication/media
 * audio focus from `dumpsys audio` or `dumpsys media_session` output.
 */
object AudioPlaybackParser {

    private val PLAYING_MEDIA_STATE_REGEX = Regex("""state=PlaybackState\s*\{state=3\b""")
    private val STARTED_PLAYBACK_STATE_REGEX = Regex("""\bstate:(started|resumed)\b""", RegexOption.IGNORE_CASE)
    private val ACTIVE_AUDIO_LINE_PKG_REGEX = Regex(
        """\b(?:pkg|package|pack)[=:]\s*([A-Za-z0-9_.]+)""",
    )

    fun parseActiveAudioPackages(
        dumpsysAudioOutput: String?,
        dumpsysMediaSessionOutput: String?,
    ): Set<String> {
        val packages = LinkedHashSet<String>()

        if (!dumpsysMediaSessionOutput.isNullOrBlank()) {
            var currentSessionPkg: String? = null
            for (line in dumpsysMediaSessionOutput.lineSequence()) {
                val trimmed = line.trim()
                if (trimmed.startsWith("Session ")) {
                    currentSessionPkg = null
                }
                val pkgMatch = ACTIVE_AUDIO_LINE_PKG_REGEX.find(trimmed)
                if (pkgMatch != null && !trimmed.startsWith("Audio")) {
                    pkgMatch.groupValues.getOrNull(1)?.takeIf { it.isNotBlank() }?.let {
                        currentSessionPkg = it
                    }
                }
                if (PLAYING_MEDIA_STATE_REGEX.containsMatchIn(trimmed)) {
                    currentSessionPkg?.let { packages += it }
                }
            }
        }

        if (!dumpsysAudioOutput.isNullOrBlank()) {
            var inAudioFocusSection = false
            for (line in dumpsysAudioOutput.lineSequence()) {
                val trimmed = line.trim()
                if (trimmed.contains("AudioPlaybackConfiguration") &&
                    STARTED_PLAYBACK_STATE_REGEX.containsMatchIn(trimmed)
                ) {
                    ACTIVE_AUDIO_LINE_PKG_REGEX.find(trimmed)?.groupValues?.getOrNull(1)?.let { pkg ->
                        packages += pkg
                    }
                }
                if (trimmed.startsWith("Audio Focus stack entries", ignoreCase = true)) {
                    inAudioFocusSection = true
                    continue
                }
                if (inAudioFocusSection) {
                    if (trimmed.isEmpty() || (!trimmed.startsWith("source:") && !trimmed.contains("pack:") && !trimmed.contains("pkg=") && trimmed.endsWith(":"))) {
                        inAudioFocusSection = false
                    } else {
                        ACTIVE_AUDIO_LINE_PKG_REGEX.find(trimmed)?.groupValues?.getOrNull(1)?.let { pkg ->
                            packages += pkg
                        }
                    }
                }
            }
        }

        return packages
    }

    /**
     * Parses running third-party / user package names from `ps -A -o ARGS` or `dumpsys activity lru`.
     */
    fun parseRunningPackagesFromShell(output: String?): Set<String> {
        if (output.isNullOrBlank()) return emptySet()
        val packages = LinkedHashSet<String>()
        val procRegex = Regex("""\b([a-zA-Z][A-Za-z0-9_]*(?:\.[A-Za-z0-9_]+)+)(?::[^\s/]*)?\b""")
        for (line in output.lineSequence()) {
            val match = procRegex.find(line) ?: continue
            val candidate = match.groupValues.getOrNull(1) ?: continue
            if (!candidate.startsWith("/")) {
                packages += candidate
            }
        }
        return packages
    }
}
