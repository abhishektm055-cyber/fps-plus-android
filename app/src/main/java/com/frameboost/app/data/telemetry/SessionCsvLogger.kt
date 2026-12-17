package com.frameboost.app.data.telemetry

import android.content.Context
import com.frameboost.app.domain.model.OverlayTelemetrySnapshot
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.BufferedWriter
import java.io.File
import java.io.FileOutputStream
import java.io.OutputStreamWriter
import java.nio.charset.StandardCharsets
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Streams per-2-second telemetry rows into CSV files inside the app's
 * FileProvider-backed export folder (`cacheDir/exports/`).
 *
 * Columns:
 * `timestamp,package,fps,one_percent_low_fps,resolution,temp_c,thermal_raw,thermal_label,fps_source,unavailable_reason,layer_name`
 */
@Singleton
class SessionCsvLogger internal constructor(
    private val exportsDir: File,
    private val clockMillis: () -> Long,
) {

    @Inject
    constructor(
        @ApplicationContext context: Context,
    ) : this(
        exportsDir = File(context.cacheDir, EXPORTS_SUBDIR),
        clockMillis = System::currentTimeMillis,
    )

    private val lock = Any()
    private var activeFile: File? = null
    private var writer: BufferedWriter? = null
    private var rowCount: Int = 0
    private var lastWriteMillis: Long = Long.MIN_VALUE

    fun isLogging(): Boolean = synchronized(lock) { writer != null }

    fun activeFilePath(): String? = synchronized(lock) { activeFile?.absolutePath }

    fun rowCount(): Int = synchronized(lock) { rowCount }

    /**
     * Opens a new timestamped CSV file under `exports/` and writes the CSV header.
     * Safe to call repeatedly; returns the active file path if already open.
     */
    fun startSession(): File? = synchronized(lock) {
        if (writer != null) {
            return activeFile
        }
        return try {
            if (!exportsDir.exists()) {
                exportsDir.mkdirs()
            }
            val fileStamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date(clockMillis()))
            val targetFile = File(exportsDir, "frameboost_session_$fileStamp.csv")
            val buffered = BufferedWriter(
                OutputStreamWriter(FileOutputStream(targetFile, false), StandardCharsets.UTF_8),
            )
            buffered.write(CSV_HEADER)
            buffered.newLine()
            buffered.flush()

            activeFile = targetFile
            writer = buffered
            rowCount = 0
            lastWriteMillis = Long.MIN_VALUE
            targetFile
        } catch (_: Exception) {
            closeLocked()
            null
        }
    }

    /**
     * Writes a CSV sample if at least [LOG_INTERVAL_MS] (2 seconds) has elapsed since the
     * previous row. Flushes immediately so partial runs survive unexpected termination.
     */
    fun appendIfDue(snapshot: OverlayTelemetrySnapshot): Boolean = synchronized(lock) {
        val out = writer ?: return false
        val now = snapshot.sampledAtMillis.takeIf { it > 0L } ?: clockMillis()
        if (lastWriteMillis != Long.MIN_VALUE && (now - lastWriteMillis) < LOG_INTERVAL_MS) {
            return false
        }
        return try {
            out.write(formatCsvRow(snapshot, now))
            out.newLine()
            out.flush()
            lastWriteMillis = now
            rowCount += 1
            true
        } catch (_: Exception) {
            false
        }
    }

    /**
     * Flushes and closes the active CSV file while keeping the last file path readable.
     */
    fun stopSession(): File? = synchronized(lock) {
        val completedFile = activeFile
        closeLocked()
        completedFile
    }

    private fun closeLocked() {
        try {
            writer?.flush()
        } catch (_: Exception) {
        }
        try {
            writer?.close()
        } catch (_: Exception) {
        }
        writer = null
        lastWriteMillis = Long.MIN_VALUE
    }

    companion object {
        const val EXPORTS_SUBDIR: String = "exports"
        const val LOG_INTERVAL_MS: Long = 2_000L
        const val CSV_HEADER: String =
            "timestamp,package,fps,one_percent_low_fps,resolution,temp_c,thermal_raw,thermal_label,fps_source,unavailable_reason,layer_name,sb_cycle,sb_apps_stopped,sb_mb_freed,avail_ram_mb"

        internal fun formatCsvRow(
            snapshot: OverlayTelemetrySnapshot,
            timestampMillis: Long,
        ): String {
            val timestamp = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss.SSS", Locale.US)
                .format(Date(timestampMillis))
            val pkg = snapshot.foregroundPackage ?: "unavailable"
            val fps = snapshot.fps?.let { String.format(Locale.US, "%.1f", it) } ?: "unavailable"
            val onePercentLow = snapshot.onePercentLowFps?.let {
                String.format(Locale.US, "%.1f", it)
            } ?: "unavailable"
            val resolution = if (snapshot.displayDensityDpi != null) {
                "${snapshot.displayResolutionLabel}@${snapshot.displayDensityDpi}dpi"
            } else {
                snapshot.displayResolutionLabel
            }
            val temp = snapshot.batteryTempCelsius?.let {
                String.format(Locale.US, "%.1f", it)
            } ?: "unavailable"
            val thermalRaw = snapshot.rawThermalStatus?.toString() ?: "unavailable"
            val thermalLabel = snapshot.thermalLevel.label
            val fpsSource = snapshot.fpsSourceLabel
            val unavailableReason = snapshot.unavailableReason ?: ""
            val layerName = snapshot.targetLayer ?: ""
            val sbCycle = snapshot.superBoost.cyclesRun.toString()
            val sbAppsStopped = (snapshot.superBoost.lastCycleRecord?.appsStoppedCount ?: 0).toString()
            val sbMbFreed = (snapshot.superBoost.lastCycleRecord?.ramFreedMb ?: 0).toString()
            val availRamMb = snapshot.availRamMb?.toString() ?: "unavailable"

            return listOf(
                escapeCsv(timestamp),
                escapeCsv(pkg),
                escapeCsv(fps),
                escapeCsv(onePercentLow),
                escapeCsv(resolution),
                escapeCsv(temp),
                escapeCsv(thermalRaw),
                escapeCsv(thermalLabel),
                escapeCsv(fpsSource),
                escapeCsv(unavailableReason),
                escapeCsv(layerName),
                escapeCsv(sbCycle),
                escapeCsv(sbAppsStopped),
                escapeCsv(sbMbFreed),
                escapeCsv(availRamMb),
            ).joinToString(separator = ",")
        }

        private fun escapeCsv(raw: String): String {
            val needsQuotes = raw.contains(',') || raw.contains('"') || raw.contains('\n') || raw.contains('\r')
            if (!needsQuotes) return raw
            return "\"${raw.replace("\"", "\"\"")}\""
        }
    }
}
