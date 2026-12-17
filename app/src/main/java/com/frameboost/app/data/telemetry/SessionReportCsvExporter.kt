package com.frameboost.app.data.telemetry

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.core.content.FileProvider
import com.frameboost.app.domain.model.SessionReport
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Formats and exports [SessionReport] records to CSV files inside `cacheDir/exports/`
 * shared securely via Android [FileProvider].
 */
@Singleton
class SessionReportCsvExporter @Inject constructor() {

    /**
     * Writes CSV content to a uniquely named file under `cacheDir/exports/` and returns
     * its content [Uri] via `<applicationId>.fileprovider`.
     */
    fun writeCsvToCache(
        context: Context,
        fileName: String,
        csvContent: String,
    ): Uri {
        val safeName = fileName.replace(Regex("[^A-Za-z0-9._-]"), "_")
        val exportDir = File(context.cacheDir, EXPORTS_DIR).apply { mkdirs() }
        val file = File(exportDir, safeName)
        file.writeText(csvContent, Charsets.UTF_8)
        val authority = "${context.packageName}.fileprovider"
        return FileProvider.getUriForFile(context, authority, file)
    }

    /**
     * Launches Android's share chooser for the exported CSV [uri].
     */
    fun shareCsvUri(
        context: Context,
        uri: Uri,
        subject: String,
    ): Boolean {
        val sendIntent = Intent(Intent.ACTION_SEND).apply {
            type = "text/csv"
            putExtra(Intent.EXTRA_STREAM, uri)
            putExtra(Intent.EXTRA_SUBJECT, subject)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        val chooser = Intent.createChooser(sendIntent, subject).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        return runCatching {
            context.startActivity(chooser)
            true
        }.getOrDefault(false)
    }

    companion object {
        private const val EXPORTS_DIR = "exports"
        private const val UNAVAILABLE = "unavailable"

        fun formatHistoryCsv(reports: List<SessionReport>): String = buildString {
            appendLine(
                listOf(
                    "id",
                    "package_name",
                    "game_name",
                    "profile_used",
                    "started_iso_utc",
                    "duration_s",
                    "avg_fps",
                    "one_percent_low_fps",
                    "min_fps",
                    "max_fps",
                    "min_temp_c",
                    "max_temp_c",
                    "battery_start_pct",
                    "battery_end_pct",
                    "battery_drain_pct",
                    "avg_ram_used_mb",
                    "peak_ram_used_mb",
                    "ram_freed_prelaunch_mb",
                    "avg_gpu_load_pct",
                    "peak_gpu_load_pct",
                    "display_resolution",
                    "display_scale",
                    "super_boost_used",
                    "super_boost_cycles",
                    "super_boost_apps_stopped",
                    "super_boost_mb_freed",
                ).joinToString(","),
            )
            val isoFormat = utcIsoFormatter()
            reports.forEach { r ->
                val avgFps = if (r.hasFpsData) formatFloat(r.avgFps) else UNAVAILABLE
                val low1 = if (r.hasFpsData) formatFloat(r.onePercentLowFps) else UNAVAILABLE
                val minFps = if (r.hasFpsData && r.minFps != null) formatFloat(r.minFps) else UNAVAILABLE
                val maxFps = if (r.hasFpsData && r.maxFps != null) formatFloat(r.maxFps) else UNAVAILABLE
                val avgGpu = r.avgGpuLoadPercent?.let(::formatFloat) ?: UNAVAILABLE
                val peakGpu = r.peakGpuLoadPercent?.let(::formatFloat) ?: UNAVAILABLE
                appendLine(
                    listOf(
                        r.id.toString(),
                        csvEscape(r.packageName),
                        csvEscape(r.gameName),
                        csvEscape(r.profileUsed.name),
                        csvEscape(isoFormat.format(Date(r.startedAtMillis))),
                        (r.durationMillis / 1000L).toString(),
                        avgFps,
                        low1,
                        minFps,
                        maxFps,
                        formatFloat(r.minTempCelsius),
                        formatFloat(r.maxTempCelsius),
                        r.batteryStartPercent.toString(),
                        r.batteryEndPercent.toString(),
                        r.batteryDrainPercent.toString(),
                        r.avgRamUsedMb.toString(),
                        r.peakRamUsedMb.toString(),
                        r.ramFreedBeforeLaunchMb.toString(),
                        avgGpu,
                        peakGpu,
                        csvEscape(r.displayResolutionLabel ?: UNAVAILABLE),
                        csvEscape(r.displayScaleLabel ?: "1.0x"),
                        r.superBoostUsed.toString(),
                        r.superBoostCyclesRun.toString(),
                        r.superBoostAppsStopped.toString(),
                        r.superBoostMbFreedTotal.toString(),
                    ).joinToString(","),
                )
            }
        }

        fun formatSingleSessionCsv(report: SessionReport): String = buildString {
            appendLine("# FPS + Session Export")
            appendLine("game_name,${csvEscape(report.gameName)}")
            appendLine("package_name,${csvEscape(report.packageName)}")
            appendLine("profile,${csvEscape(report.profileUsed.name)}")
            appendLine("duration_seconds,${report.durationMillis / 1000L}")
            appendLine("avg_fps,${if (report.hasFpsData) formatFloat(report.avgFps) else UNAVAILABLE}")
            appendLine("one_percent_low_fps,${if (report.hasFpsData) formatFloat(report.onePercentLowFps) else UNAVAILABLE}")
            appendLine("min_temp_c,${formatFloat(report.minTempCelsius)}")
            appendLine("max_temp_c,${formatFloat(report.maxTempCelsius)}")
            appendLine("avg_gpu_load_pct,${report.avgGpuLoadPercent?.let(::formatFloat) ?: UNAVAILABLE}")
            appendLine("display_resolution,${csvEscape(report.displayResolutionLabel ?: UNAVAILABLE)}")
            appendLine("display_scale,${csvEscape(report.displayScaleLabel ?: "1.0x")}")
            appendLine("super_boost_used,${report.superBoostUsed}")
            appendLine("super_boost_cycles,${report.superBoostCyclesRun}")
            appendLine("super_boost_apps_stopped,${report.superBoostAppsStopped}")
            appendLine("super_boost_mb_freed,${report.superBoostMbFreedTotal}")
            appendLine()
            appendLine("sample_index,fps,frame_time_ms,temp_c,gpu_load_pct")
            val count = maxOf(
                report.fpsSamples.size,
                report.frameTimeSamplesMs.size,
                report.tempSamplesCelsius.size,
                report.gpuLoadSamplesPercent.size,
            )
            for (i in 0 until count) {
                val fps = report.fpsSamples.getOrNull(i)?.let(::formatFloat) ?: ""
                val frameMs = report.frameTimeSamplesMs.getOrNull(i)?.let(::formatFloat) ?: ""
                val temp = report.tempSamplesCelsius.getOrNull(i)?.let(::formatFloat) ?: ""
                val gpu = report.gpuLoadSamplesPercent.getOrNull(i)?.let(::formatFloat) ?: ""
                appendLine("$i,$fps,$frameMs,$temp,$gpu")
            }
        }

        internal fun csvEscape(raw: String): String {
            val needsQuotes = raw.contains(',') || raw.contains('"') || raw.contains('\n') || raw.contains('\r')
            if (!needsQuotes) return raw
            return "\"${raw.replace("\"", "\"\"")}\""
        }

        private fun formatFloat(value: Float): String =
            if (value.isFinite()) String.format(Locale.US, "%.2f", value) else UNAVAILABLE

        private fun utcIsoFormatter(): SimpleDateFormat =
            SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'", Locale.US).apply {
                timeZone = TimeZone.getTimeZone("UTC")
            }
    }
}
