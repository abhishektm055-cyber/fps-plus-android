package com.frameboost.app.data.telemetry

import android.content.Context
import com.frameboost.app.data.shizuku.ForegroundPackageParser
import com.frameboost.app.data.shizuku.ShizukuFrameRateSource
import com.frameboost.app.data.shizuku.SurfaceFlingerParser
import com.frameboost.app.domain.shizuku.ShellExecutor
import com.frameboost.app.domain.shizuku.ShizukuConnectionState
import com.frameboost.app.domain.shizuku.ShizukuGateway
import com.frameboost.app.util.DispatcherProvider
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.withContext
import java.io.File
import java.nio.charset.StandardCharsets
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Captures raw SurfaceFlinger `--list`, candidate `--latency`, `gfxinfo framestats`,
 * foreground activity/window dumps, and `dumpsys thermalservice` into a shareable text
 * file under `cacheDir/exports/` for on-device FPS and thermal troubleshooting.
 */
@Singleton
class FpsDiagnosticsDumper internal constructor(
    private val exportsDir: File,
    private val shizukuGateway: ShizukuGateway,
    private val shellExecutor: ShellExecutor,
    private val thermalReader: () -> BatteryAndThermalInfo,
    private val dispatchers: DispatcherProvider,
) {

    @Inject
    constructor(
        @ApplicationContext context: Context,
        shizukuGateway: ShizukuGateway,
        shellExecutor: ShellExecutor,
        thermalAndBatteryReader: ThermalAndBatteryReader,
        dispatchers: DispatcherProvider,
    ) : this(
        exportsDir = File(context.cacheDir, SessionCsvLogger.EXPORTS_SUBDIR),
        shizukuGateway = shizukuGateway,
        shellExecutor = shellExecutor,
        thermalReader = { thermalAndBatteryReader.read() },
        dispatchers = dispatchers,
    )

    suspend fun dumpToExportsFile(targetPackageHint: String? = null): Result<File> =
        withContext(dispatchers.io) {
            runCatching {
                if (!exportsDir.exists()) {
                    exportsDir.mkdirs()
                }
                val stamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
                val outFile = File(exportsDir, "fps_diagnostics_$stamp.txt")
                val report = buildDiagnosticText(targetPackageHint)
                outFile.writeText(report, StandardCharsets.UTF_8)
                outFile
            }
        }

    private suspend fun buildDiagnosticText(targetPackageHint: String?): String {
        val shizukuState = shizukuGateway.refreshState()
        val thermal = thermalReader()

        return buildString {
            appendLine("=== FPS + FPS & THERMAL DIAGNOSTICS ===")
            appendLine("Shizuku state: ${shizukuState.name}")
            appendLine("Target hint: ${targetPackageHint ?: "none"}")
            appendLine(
                "Android thermal: raw=${thermal.rawThermalStatus}, " +
                    "label=${thermal.thermalLevel.label}, " +
                    "battery=${thermal.batteryPercent}%, temp=${thermal.batteryTempCelsius}C",
            )

            if (shizukuState != ShizukuConnectionState.GRANTED) {
                appendLine("Shizuku is not granted; cannot dump SurfaceFlinger or gfxinfo.")
                return@buildString
            }

            val actRes = shellExecutor.execute(ShizukuFrameRateSource.CMD_ACTIVITY_ACTIVITIES)
            val winRes = shellExecutor.execute(ShizukuFrameRateSource.CMD_WINDOW_WINDOWS)
            val fgPkg = targetPackageHint?.takeIf { it.isNotBlank() }
                ?: ForegroundPackageParser.parse(actRes.stdout, winRes.stdout)
            appendLine("Resolved foreground package: ${fgPkg ?: "unavailable"}")

            val listRes = shellExecutor.execute(ShizukuFrameRateSource.CMD_SURFACE_FLINGER_LIST)
            appendLine()
            appendLine("--- dumpsys SurfaceFlinger --list (exit=${listRes.exitCode}) ---")
            appendLine(listRes.stdout.ifBlank { listRes.errorMessage ?: listRes.stderr })

            if (fgPkg != null && listRes.isSuccess) {
                val candidates = SurfaceFlingerParser.rankCandidateLayers(
                    layersOutput = listRes.stdout,
                    packageName = fgPkg,
                    maxCandidates = 8,
                )
                appendLine()
                appendLine("--- Candidate stripped layers (${candidates.size}) ---")
                for (layer in candidates) {
                    appendLine("  * $layer")
                    val latRes = shellExecutor.execute(
                        ShizukuFrameRateSource.buildSurfaceFlingerLatencyCommand(layer),
                    )
                    appendLine("--- --latency \"$layer\" (exit=${latRes.exitCode}) ---")
                    appendLine(latRes.stdout.ifBlank { latRes.errorMessage ?: latRes.stderr })
                }
            }

            if (fgPkg != null) {
                val gfxRes = shellExecutor.execute(ShizukuFrameRateSource.buildGfxInfoCommand(fgPkg))
                appendLine()
                appendLine("--- dumpsys gfxinfo $fgPkg framestats (exit=${gfxRes.exitCode}) ---")
                appendLine(gfxRes.stdout.ifBlank { gfxRes.errorMessage ?: gfxRes.stderr })
            }

            val thermRes = shellExecutor.execute("dumpsys thermalservice")
            appendLine()
            appendLine("--- dumpsys thermalservice (exit=${thermRes.exitCode}) ---")
            appendLine(thermRes.stdout.ifBlank { thermRes.errorMessage ?: thermRes.stderr })
        }
    }
}
