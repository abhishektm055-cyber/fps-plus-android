package com.frameboost.app.data.local.converter

import androidx.room.TypeConverter
import com.frameboost.app.domain.model.PerformanceProfile

/**
 * Room [TypeConverter] definitions for domain enums and compact numeric telemetry series.
 */
class FrameBoostTypeConverters {

    /**
     * Serializes a [PerformanceProfile] as its enum name, defaulting to [PerformanceProfile.BALANCED].
     */
    @TypeConverter
    fun fromPerformanceProfile(profile: PerformanceProfile?): String =
        (profile ?: PerformanceProfile.BALANCED).name

    /**
     * Restores a [PerformanceProfile] from persisted text, falling back safely to
     * [PerformanceProfile.BALANCED] when null, blank, or unrecognized.
     */
    @TypeConverter
    fun toPerformanceProfile(raw: String?): PerformanceProfile {
        val normalized = raw?.trim().orEmpty()
        if (normalized.isEmpty()) return PerformanceProfile.BALANCED
        return PerformanceProfile.entries.firstOrNull {
            it.name.equals(normalized, ignoreCase = true)
        } ?: PerformanceProfile.BALANCED
    }

    /**
     * Encodes finite telemetry [Float] samples into a compact comma-separated string.
     */
    @TypeConverter
    fun fromFloatList(values: List<Float>?): String {
        if (values.isNullOrEmpty()) return ""
        return values.asSequence()
            .filter { it.isFinite() }
            .joinToString(separator = ",")
    }

    /**
     * Decodes a comma-separated string back into finite [Float] samples, ignoring blank or malformed tokens.
     */
    @TypeConverter
    fun toFloatList(raw: String?): List<Float> {
        if (raw.isNullOrBlank()) return emptyList()
        return raw.split(',')
            .asSequence()
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .mapNotNull { token -> token.toFloatOrNull()?.takeIf { it.isFinite() } }
            .toList()
    }
}
