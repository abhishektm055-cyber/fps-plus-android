package com.frameboost.app.data.telemetry

import com.frameboost.app.domain.model.CpuClusterSummary
import com.frameboost.app.domain.model.CpuCoreReading
import com.frameboost.app.domain.model.GameModeStatus
import com.frameboost.app.domain.model.GpuTelemetry
import com.frameboost.app.domain.model.HardwareProbeSnapshot
import com.frameboost.app.domain.model.SysfsAccessStatus
import com.frameboost.app.domain.model.SysfsPathProbe
import com.frameboost.app.domain.optimizer.HardwareTelemetryGateway
import com.frameboost.app.util.DispatcherProvider
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileNotFoundException
import java.io.IOException
import javax.inject.Singleton
import kotlin.math.roundToInt

/**
 * Reads Exynos / Mali / generic Linux sysfs telemetry nodes under [sysfsRoot]
 * (typically `/sys`) and pairs them with [AndroidGameModeGateway] status.
 *
 * Every CPU and GPU sysfs path probed is logged into [HardwareProbeSnapshot.sysfsProbes]
 * with its [SysfsAccessStatus] and optional short sample value so blocked or absent
 * kernel nodes never crash or produce fabricated telemetry.
 */
@Singleton
class SysfsHardwareProbe internal constructor(
    private val sysfsRoot: File,
    private val gameModeGateway: AndroidGameModeGateway,
    private val dispatchers: DispatcherProvider,
    private val clockMillis: () -> Long,
    private val sysfsFileReader: SysfsFileReader,
) : HardwareTelemetryGateway {

    constructor(
        sysfsRoot: File = File(DEFAULT_SYSFS_ROOT),
        gameModeGateway: AndroidGameModeGateway,
        dispatchers: DispatcherProvider,
    ) : this(
        sysfsRoot = sysfsRoot,
        gameModeGateway = gameModeGateway,
        dispatchers = dispatchers,
        clockMillis = System::currentTimeMillis,
        sysfsFileReader = DefaultSysfsFileReader,
    )

    override suspend fun probeHardware(): HardwareProbeSnapshot = withContext(dispatchers.io) {
        val probes = mutableListOf<SysfsPathProbe>()
        val cpuProbe = probeCpuInternal(probes)
        val gpu = probeGpuInternal(probes)
        val gameMode = gameModeGateway.readGameModeStatus()

        HardwareProbeSnapshot(
            clusters = cpuProbe.clusters,
            totalCoresDetected = cpuProbe.totalCoresDetected,
            readableCoreCount = cpuProbe.readableCoreCount,
            gpu = gpu,
            gameMode = gameMode,
            sysfsProbes = probes.toList(),
            capturedAtMillis = clockMillis(),
        )
    }

    override suspend fun readCpuClusters(): List<CpuClusterSummary> = withContext(dispatchers.io) {
        val probes = mutableListOf<SysfsPathProbe>()
        probeCpuInternal(probes).clusters
    }

    override suspend fun readGpuTelemetry(): GpuTelemetry = withContext(dispatchers.io) {
        val probes = mutableListOf<SysfsPathProbe>()
        probeGpuInternal(probes)
    }

    override fun readGameModeStatus(): GameModeStatus = gameModeGateway.readGameModeStatus()

    private fun probeCpuInternal(probes: MutableList<SysfsPathProbe>): CpuProbeResult {
        val cpuRootDir = File(sysfsRoot, CPU_DEVICES_REL_PATH)
        val cpuDirs = discoverCpuCoreDirs(cpuRootDir, probes)
        if (cpuDirs.isEmpty()) {
            return CpuProbeResult(
                clusters = emptyList(),
                totalCoresDetected = 0,
                readableCoreCount = 0,
            )
        }

        val readings = cpuDirs.map { (coreIndex, cpuDir) ->
            readSingleCore(coreIndex, cpuDir, probes)
        }

        val clusters = groupCoresIntoClusters(readings)
        val readableCoreCount = readings.count { it.scalingCurFreqKhz != null }

        return CpuProbeResult(
            clusters = clusters,
            totalCoresDetected = readings.size,
            readableCoreCount = readableCoreCount,
        )
    }

    private fun discoverCpuCoreDirs(
        cpuRootDir: File,
        probes: MutableList<SysfsPathProbe>,
    ): List<Pair<Int, File>> {
        val exists = try {
            cpuRootDir.exists()
        } catch (_: SecurityException) {
            probes += SysfsPathProbe(
                path = cpuRootDir.invariantSeparatorsPath,
                status = SysfsAccessStatus.PERMISSION_DENIED,
            )
            return emptyList()
        }

        if (!exists || !cpuRootDir.isDirectory) {
            probes += SysfsPathProbe(
                path = cpuRootDir.invariantSeparatorsPath,
                status = SysfsAccessStatus.NOT_FOUND,
            )
            return emptyList()
        }

        val children = try {
            cpuRootDir.listFiles()
        } catch (_: SecurityException) {
            probes += SysfsPathProbe(
                path = cpuRootDir.invariantSeparatorsPath,
                status = SysfsAccessStatus.PERMISSION_DENIED,
            )
            return emptyList()
        }

        if (children == null) {
            probes += SysfsPathProbe(
                path = cpuRootDir.invariantSeparatorsPath,
                status = SysfsAccessStatus.PERMISSION_DENIED,
            )
            return emptyList()
        }

        return children
            .mapNotNull { entry ->
                val match = CPU_CORE_DIR_REGEX.matchEntire(entry.name) ?: return@mapNotNull null
                if (!entry.isDirectory) return@mapNotNull null
                val index = match.groupValues[1].toIntOrNull() ?: return@mapNotNull null
                index to entry
            }
            .sortedBy { it.first }
    }

    private fun readSingleCore(
        coreIndex: Int,
        cpuDir: File,
        probes: MutableList<SysfsPathProbe>,
    ): CpuCoreReading {
        val cpufreqDir = File(cpuDir, "cpufreq")

        val curFreqKhz = probeParsedNode(
            file = File(cpufreqDir, "scaling_cur_freq"),
            probes = probes,
        ) { raw ->
            raw.toLongOrNull()?.takeIf { it >= 0L }
        }

        val maxFreqKhz = probeParsedNode(
            file = File(cpufreqDir, "cpuinfo_max_freq"),
            probes = probes,
        ) { raw ->
            raw.toLongOrNull()?.takeIf { it > 0L }
        }

        val governor = probeParsedNode(
            file = File(cpufreqDir, "scaling_governor"),
            probes = probes,
        ) { raw ->
            raw.takeIf { it.isNotBlank() }
        }

        return CpuCoreReading(
            coreIndex = coreIndex,
            scalingCurFreqKhz = curFreqKhz,
            cpuInfoMaxFreqKhz = maxFreqKhz,
            governor = governor,
        )
    }

    private fun groupCoresIntoClusters(readings: List<CpuCoreReading>): List<CpuClusterSummary> {
        val groupedByMaxMhz = readings
            .mapNotNull { reading ->
                val maxKhz = reading.cpuInfoMaxFreqKhz ?: return@mapNotNull null
                val maxMhz = (maxKhz / KHZ_PER_MHZ).toInt()
                maxMhz to reading
            }
            .groupBy(
                keySelector = { it.first },
                valueTransform = { it.second },
            )

        return groupedByMaxMhz.entries
            .sortedBy { it.key }
            .mapIndexed { clusterIndex, (maxFreqMhz, clusterReadings) ->
                val sortedReadings = clusterReadings.sortedBy { it.coreIndex }
                val coreIndices = sortedReadings.map { it.coreIndex }
                val currentFreqsMhz = sortedReadings.map { reading ->
                    reading.scalingCurFreqKhz?.let { (it / KHZ_PER_MHZ).toInt() }
                }
                val readableFreqs = currentFreqsMhz.filterNotNull()
                val avgCurrentFreqMhz = if (readableFreqs.isNotEmpty()) {
                    readableFreqs.average().roundToInt()
                } else {
                    null
                }
                val governor = sortedReadings
                    .mapNotNull { it.governor }
                    .groupingBy { it }
                    .eachCount()
                    .maxByOrNull { it.value }
                    ?.key

                CpuClusterSummary(
                    clusterIndex = clusterIndex,
                    maxFreqMhz = maxFreqMhz,
                    coreIndices = coreIndices,
                    currentFreqsMhz = currentFreqsMhz,
                    avgCurrentFreqMhz = avgCurrentFreqMhz,
                    governor = governor,
                )
            }
    }

    private fun probeGpuInternal(probes: MutableList<SysfsPathProbe>): GpuTelemetry {
        val clockMhz = probeParsedNode(
            file = File(sysfsRoot, GPU_CLOCK_REL_PATH),
            probes = probes,
        ) { raw ->
            parseGpuClockMhz(raw)
        }

        // 1. Exynos /sys/kernel/gpu/gpu_busy
        probeGpuLoadFile(File(sysfsRoot, GPU_BUSY_REL_PATH), clockMhz, probes)?.let { return it }

        // 2. Generic Mali /sys/class/misc/mali0/device/utilization
        probeGpuLoadFile(File(sysfsRoot, MALI0_UTILIZATION_REL_PATH), clockMhz, probes)?.let { return it }

        // 3. Dynamic Exynos Mali /sys/devices/platform/*.mali/utilization
        val maliPlatformFiles = discoverMaliPlatformUtilizationFiles(probes)
        for (maliFile in maliPlatformFiles) {
            probeGpuLoadFile(maliFile, clockMhz, probes)?.let { return it }
        }

        // 4. Legacy Mali /sys/devices/platform/mali.0/utilization
        probeGpuLoadFile(File(sysfsRoot, MALI_DOT_ZERO_UTILIZATION_REL_PATH), clockMhz, probes)?.let { return it }

        // 5. Adreno KGSL /sys/class/kgsl/kgsl-3d0/gpu_busy_percentage
        probeGpuLoadFile(File(sysfsRoot, KGSL_BUSY_REL_PATH), clockMhz, probes)?.let { return it }

        return GpuTelemetry(
            loadPercent = null,
            clockMhz = clockMhz,
            sourcePath = null,
            isAvailable = false,
        )
    }

    private fun discoverMaliPlatformUtilizationFiles(
        probes: MutableList<SysfsPathProbe>,
    ): List<File> {
        val platformDir = File(sysfsRoot, PLATFORM_DEVICES_REL_PATH)
        val patternPath = File(platformDir, "*.mali/utilization").invariantSeparatorsPath

        val exists = try {
            platformDir.exists()
        } catch (_: SecurityException) {
            probes += SysfsPathProbe(
                path = patternPath,
                status = SysfsAccessStatus.PERMISSION_DENIED,
            )
            return emptyList()
        }

        if (!exists || !platformDir.isDirectory) {
            probes += SysfsPathProbe(
                path = patternPath,
                status = SysfsAccessStatus.NOT_FOUND,
            )
            return emptyList()
        }

        val children = try {
            platformDir.listFiles()
        } catch (_: SecurityException) {
            probes += SysfsPathProbe(
                path = patternPath,
                status = SysfsAccessStatus.PERMISSION_DENIED,
            )
            return emptyList()
        }

        if (children == null) {
            probes += SysfsPathProbe(
                path = patternPath,
                status = SysfsAccessStatus.PERMISSION_DENIED,
            )
            return emptyList()
        }

        val maliDirs = children
            .filter { it.isDirectory && it.name.endsWith(".mali") }
            .sortedBy { it.name }

        if (maliDirs.isEmpty()) {
            probes += SysfsPathProbe(
                path = patternPath,
                status = SysfsAccessStatus.NOT_FOUND,
            )
            return emptyList()
        }

        return maliDirs.map { File(it, "utilization") }
    }

    private fun probeGpuLoadFile(
        file: File,
        clockMhz: Int?,
        probes: MutableList<SysfsPathProbe>,
    ): GpuTelemetry? {
        val loadPercent = probeParsedNode(file, probes) { raw ->
            parseGpuLoadPercent(raw)
        } ?: return null

        return GpuTelemetry(
            loadPercent = loadPercent,
            clockMhz = clockMhz,
            sourcePath = file.invariantSeparatorsPath,
            isAvailable = true,
        )
    }

    private inline fun <T> probeParsedNode(
        file: File,
        probes: MutableList<SysfsPathProbe>,
        parser: (String) -> T?,
    ): T? {
        val path = file.invariantSeparatorsPath
        return when (val result = sysfsFileReader.read(file)) {
            is SysfsReadResult.NotFound -> {
                probes += SysfsPathProbe(path = path, status = SysfsAccessStatus.NOT_FOUND)
                null
            }
            is SysfsReadResult.PermissionDenied -> {
                probes += SysfsPathProbe(path = path, status = SysfsAccessStatus.PERMISSION_DENIED)
                null
            }
            is SysfsReadResult.Unreadable -> {
                probes += SysfsPathProbe(path = path, status = SysfsAccessStatus.UNPARSEABLE)
                null
            }
            is SysfsReadResult.Content -> {
                val sample = sanitizeSample(result.trimmed)
                val parsed = parser(result.trimmed)
                if (parsed == null) {
                    probes += SysfsPathProbe(
                        path = path,
                        status = SysfsAccessStatus.UNPARSEABLE,
                        sampleValue = sample,
                    )
                    null
                } else {
                    probes += SysfsPathProbe(
                        path = path,
                        status = SysfsAccessStatus.READABLE,
                        sampleValue = sample,
                    )
                    parsed
                }
            }
        }
    }

    private fun sanitizeSample(trimmed: String): String? {
        if (trimmed.isEmpty()) return null
        val singleLine = trimmed.replace(WHITESPACE_COLLAPSE_REGEX, " ").trim()
        return if (singleLine.length <= MAX_SAMPLE_LENGTH) {
            singleLine
        } else {
            singleLine.take(MAX_SAMPLE_LENGTH)
        }
    }

    private data class CpuProbeResult(
        val clusters: List<CpuClusterSummary>,
        val totalCoresDetected: Int,
        val readableCoreCount: Int,
    )

    internal interface SysfsFileReader {
        fun read(file: File): SysfsReadResult
    }

    internal sealed interface SysfsReadResult {
        data object NotFound : SysfsReadResult
        data object PermissionDenied : SysfsReadResult
        data object Unreadable : SysfsReadResult
        data class Content(val trimmed: String) : SysfsReadResult
    }

    internal object DefaultSysfsFileReader : SysfsFileReader {
        override fun read(file: File): SysfsReadResult =
            try {
                if (!file.exists()) {
                    SysfsReadResult.NotFound
                } else if (!file.canRead()) {
                    SysfsReadResult.PermissionDenied
                } else {
                    SysfsReadResult.Content(file.readText().trim())
                }
            } catch (_: SecurityException) {
                SysfsReadResult.PermissionDenied
            } catch (e: FileNotFoundException) {
                if (isPermissionMessage(e.message) || safeExists(file)) {
                    SysfsReadResult.PermissionDenied
                } else {
                    SysfsReadResult.NotFound
                }
            } catch (e: IOException) {
                if (isPermissionMessage(e.message)) {
                    SysfsReadResult.PermissionDenied
                } else {
                    SysfsReadResult.Unreadable
                }
            }

        private fun safeExists(file: File): Boolean =
            try {
                file.exists()
            } catch (_: SecurityException) {
                true
            }

        private fun isPermissionMessage(message: String?): Boolean {
            if (message.isNullOrBlank()) return false
            val lower = message.lowercase()
            return lower.contains("permission denied") ||
                lower.contains("eacces") ||
                lower.contains("eperm") ||
                lower.contains("operation not permitted")
        }
    }

    companion object {
        const val DEFAULT_SYSFS_ROOT: String = "/sys"

        private const val CPU_DEVICES_REL_PATH = "devices/system/cpu"
        private const val GPU_CLOCK_REL_PATH = "kernel/gpu/gpu_clock"
        private const val GPU_BUSY_REL_PATH = "kernel/gpu/gpu_busy"
        private const val MALI0_UTILIZATION_REL_PATH = "class/misc/mali0/device/utilization"
        private const val PLATFORM_DEVICES_REL_PATH = "devices/platform"
        private const val MALI_DOT_ZERO_UTILIZATION_REL_PATH = "devices/platform/mali.0/utilization"
        private const val KGSL_BUSY_REL_PATH = "class/kgsl/kgsl-3d0/gpu_busy_percentage"

        private const val KHZ_PER_MHZ = 1000L
        private const val MAX_SAMPLE_LENGTH = 64

        private val CPU_CORE_DIR_REGEX = Regex("^cpu(\\d+)$")
        private val WHITESPACE_COLLAPSE_REGEX = Regex("\\s+")

        /**
         * Parses GPU utilization strings such as `"37 %"`, `"48%"`, or `"42"` into
         * a finite percentage in `0f..100f`, rejecting `NaN`, infinite, or out-of-range values.
         */
        internal fun parseGpuLoadPercent(raw: String): Float? {
            val trimmed = raw.trim()
            if (trimmed.isEmpty()) return null
            val numericPart = trimmed.removeSuffix("%").trim()
            val value = numericPart.toFloatOrNull() ?: return null
            if (value.isNaN() || value.isInfinite()) return null
            if (value < 0f || value > 100f) return null
            return value
        }

        /**
         * Parses GPU clock strings in MHz (e.g. `"572"`, `"572 MHz"`), kHz (`"572000"`),
         * or Hz (`"572000000"`) into integer MHz.
         */
        internal fun parseGpuClockMhz(raw: String): Int? {
            val trimmed = raw.trim()
            if (trimmed.isEmpty()) return null
            val lower = trimmed.lowercase()

            return when {
                lower.endsWith("mhz") -> {
                    val value = lower.removeSuffix("mhz").trim().toLongOrNull() ?: return null
                    value.takeIf { it >= 0L }?.toInt()
                }
                lower.endsWith("khz") -> {
                    val value = lower.removeSuffix("khz").trim().toLongOrNull() ?: return null
                    value.takeIf { it >= 0L }?.div(1000L)?.toInt()
                }
                lower.endsWith("hz") -> {
                    val value = lower.removeSuffix("hz").trim().toLongOrNull() ?: return null
                    value.takeIf { it >= 0L }?.div(1_000_000L)?.toInt()
                }
                else -> {
                    val value = trimmed.toLongOrNull() ?: return null
                    if (value < 0L) return null
                    when {
                        value > 10_000_000L -> (value / 1_000_000L).toInt()
                        value > 10_000L -> (value / 1000L).toInt()
                        else -> value.toInt()
                    }
                }
            }
        }
    }
}
