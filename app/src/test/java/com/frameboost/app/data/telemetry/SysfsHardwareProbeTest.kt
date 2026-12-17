package com.frameboost.app.data.telemetry

import android.app.GameManager
import android.os.Build
import com.frameboost.app.domain.model.GameModeStatus
import com.frameboost.app.domain.model.GameModeType
import com.frameboost.app.domain.model.SysfsAccessStatus
import com.frameboost.app.util.DispatcherProvider
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestCoroutineScheduler
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

/**
 * Pure JVM JUnit4 tests for [SysfsHardwareProbe] and [AndroidGameModeGateway].
 */
class SysfsHardwareProbeTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun `probes Exynos 1330 topology with 6 little A55 and 2 big A78 cores plus gpu_busy`() =
        runTest {
            val root = tempFolder.root
            // 6x Cortex-A55 @ 2000 MHz
            val littleFreqsKhz = listOf(1200000L, 1200000L, 1400000L, 1400000L, 1600000L, 1600000L)
            littleFreqsKhz.forEachIndexed { coreIndex, curKhz ->
                writeCpuCore(
                    root = root,
                    coreIndex = coreIndex,
                    curFreq = curKhz.toString(),
                    maxFreq = "2000000",
                    governor = "energy_aware",
                )
            }
            // 2x Cortex-A78 @ 2400 MHz
            val bigFreqsKhz = listOf(1800000L, 2200000L)
            bigFreqsKhz.forEachIndexed { offset, curKhz ->
                writeCpuCore(
                    root = root,
                    coreIndex = 6 + offset,
                    curFreq = curKhz.toString(),
                    maxFreq = "2400000",
                    governor = "energy_aware",
                )
            }

            // Exynos GPU sysfs nodes
            writeSysfsFile(root, "kernel/gpu/gpu_busy", "48 %\n")
            writeSysfsFile(root, "kernel/gpu/gpu_clock", "572\n")

            val probe = createProbe(
                root = root,
                scheduler = testScheduler,
                gameModeStatus = GameModeStatus(
                    mode = GameModeType.PERFORMANCE,
                    apiSupported = true,
                    detail = "Android Game Mode: Performance.",
                ),
                clockMillis = { 1_700_000_000_000L },
            )

            val snapshot = probe.probeHardware()

            assertEquals(8, snapshot.totalCoresDetected)
            assertEquals(8, snapshot.readableCoreCount)
            assertEquals(1_700_000_000_000L, snapshot.capturedAtMillis)
            assertEquals(GameModeType.PERFORMANCE, snapshot.gameMode.mode)

            assertEquals(2, snapshot.clusters.size)

            val littleCluster = snapshot.clusters[0]
            assertEquals(0, littleCluster.clusterIndex)
            assertEquals(2000, littleCluster.maxFreqMhz)
            assertEquals(listOf(0, 1, 2, 3, 4, 5), littleCluster.coreIndices)
            assertEquals(listOf(1200, 1200, 1400, 1400, 1600, 1600), littleCluster.currentFreqsMhz)
            assertEquals(1400, littleCluster.avgCurrentFreqMhz)
            assertEquals("energy_aware", littleCluster.governor)

            val bigCluster = snapshot.clusters[1]
            assertEquals(1, bigCluster.clusterIndex)
            assertEquals(2400, bigCluster.maxFreqMhz)
            assertEquals(listOf(6, 7), bigCluster.coreIndices)
            assertEquals(listOf(1800, 2200), bigCluster.currentFreqsMhz)
            assertEquals(2000, bigCluster.avgCurrentFreqMhz)
            assertEquals("energy_aware", bigCluster.governor)

            assertTrue(snapshot.gpu.isAvailable)
            assertEquals(48f, snapshot.gpu.loadPercent!!, 0.01f)
            assertEquals(572, snapshot.gpu.clockMhz)
            assertTrue(snapshot.gpu.sourcePath!!.endsWith("kernel/gpu/gpu_busy"))

            // 8 cores * 3 files + gpu_clock + gpu_busy = 26 probes, all READABLE
            assertEquals(26, snapshot.sysfsProbes.size)
            assertTrue(snapshot.sysfsProbes.all { it.status == SysfsAccessStatus.READABLE })
            val gpuBusyProbe = snapshot.sysfsProbes.first { it.path.endsWith("kernel/gpu/gpu_busy") }
            assertEquals("48 %", gpuBusyProbe.sampleValue)
        }

    @Test
    fun `handles partial per-core read failures and sorts core indices numerically`() = runTest {
        val root = tempFolder.root
        // Create cores 0..2 plus core 10 to verify numeric sorting (10 after 2, not before)
        writeCpuCore(root, 0, curFreq = "1500000", maxFreq = "2000000", governor = "energy_aware")
        // Core 1 has unparseable scaling_cur_freq, readable maxFreq and governor
        writeCpuCore(root, 1, curFreq = "offline", maxFreq = "2000000", governor = "energy_aware")
        // Core 2 has SecurityException on scaling_cur_freq and missing governor
        writeCpuCore(root, 2, curFreq = "1700000", maxFreq = "2000000", governor = null)
        // Core 10 has missing cpuinfo_max_freq so it is excluded from clusters cleanly
        writeCpuCore(root, 10, curFreq = "1900000", maxFreq = null, governor = "schedutil")

        val simulatedDeniedPath = File(root, "devices/system/cpu/cpu2/cpufreq/scaling_cur_freq")
            .invariantSeparatorsPath

        val customReader = object : SysfsHardwareProbe.SysfsFileReader {
            override fun read(file: File): SysfsHardwareProbe.SysfsReadResult {
                if (file.invariantSeparatorsPath == simulatedDeniedPath) {
                    return SysfsHardwareProbe.SysfsReadResult.PermissionDenied
                }
                return SysfsHardwareProbe.DefaultSysfsFileReader.read(file)
            }
        }

        val probe = SysfsHardwareProbe(
            sysfsRoot = root,
            gameModeGateway = AndroidGameModeGateway(Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                GameManager.GAME_MODE_STANDARD
            },
            dispatchers = testDispatchers(testScheduler),
            clockMillis = { 1234L },
            sysfsFileReader = customReader,
        )

        val snapshot = probe.probeHardware()

        assertEquals(4, snapshot.totalCoresDetected)
        // Cores 0 and 10 had readable scaling_cur_freq; cores 1 and 2 failed
        assertEquals(2, snapshot.readableCoreCount)
        assertEquals(1, snapshot.clusters.size)

        val cluster = snapshot.clusters.single()
        assertEquals(listOf(0, 1, 2), cluster.coreIndices)
        assertEquals(listOf(1500, null, null), cluster.currentFreqsMhz)
        assertEquals(1500, cluster.avgCurrentFreqMhz)
        assertEquals("energy_aware", cluster.governor)

        val probesBySuffix = snapshot.sysfsProbes.associateBy {
            it.path.substringAfter("devices/system/cpu/")
        }
        assertEquals(
            SysfsAccessStatus.UNPARSEABLE,
            probesBySuffix["cpu1/cpufreq/scaling_cur_freq"]?.status,
        )
        assertEquals(
            "offline",
            probesBySuffix["cpu1/cpufreq/scaling_cur_freq"]?.sampleValue,
        )
        assertEquals(
            SysfsAccessStatus.PERMISSION_DENIED,
            probesBySuffix["cpu2/cpufreq/scaling_cur_freq"]?.status,
        )
        assertNull(probesBySuffix["cpu2/cpufreq/scaling_cur_freq"]?.sampleValue)
        assertEquals(
            SysfsAccessStatus.NOT_FOUND,
            probesBySuffix["cpu2/cpufreq/scaling_governor"]?.status,
        )
        assertEquals(
            SysfsAccessStatus.NOT_FOUND,
            probesBySuffix["cpu10/cpufreq/cpuinfo_max_freq"]?.status,
        )
        assertEquals(
            SysfsAccessStatus.READABLE,
            probesBySuffix["cpu10/cpufreq/scaling_cur_freq"]?.status,
        )
    }

    @Test
    fun `discovers dynamic platform mali utilization when higher-priority GPU paths are absent`() =
        runTest {
            val root = tempFolder.root
            // Make gpu_busy unparseable so probe falls through to *.mali/utilization
            writeSysfsFile(root, "kernel/gpu/gpu_busy", "NaN")
            writeSysfsFile(root, "kernel/gpu/gpu_clock", "949000 kHz")
            writeSysfsFile(root, "devices/platform/17500000.mali/utilization", "63")

            val probe = createProbe(root = root, scheduler = testScheduler)
            val snapshot = probe.probeHardware()

            assertTrue(snapshot.gpu.isAvailable)
            assertEquals(63f, snapshot.gpu.loadPercent!!, 0.01f)
            assertEquals(949, snapshot.gpu.clockMhz)
            assertTrue(snapshot.gpu.sourcePath!!.endsWith("devices/platform/17500000.mali/utilization"))

            val gpuProbes = snapshot.sysfsProbes.associateBy {
                it.path.removePrefix(root.invariantSeparatorsPath + "/")
            }
            assertEquals(SysfsAccessStatus.READABLE, gpuProbes["kernel/gpu/gpu_clock"]?.status)
            assertEquals(SysfsAccessStatus.UNPARSEABLE, gpuProbes["kernel/gpu/gpu_busy"]?.status)
            assertEquals(
                SysfsAccessStatus.NOT_FOUND,
                gpuProbes["class/misc/mali0/device/utilization"]?.status,
            )
            assertEquals(
                SysfsAccessStatus.READABLE,
                gpuProbes["devices/platform/17500000.mali/utilization"]?.status,
            )
            assertEquals("63", gpuProbes["devices/platform/17500000.mali/utilization"]?.sampleValue)
        }

    @Test
    fun `returns unavailable GPU with null loadPercent when no GPU sysfs path is readable`() =
        runTest {
            val root = tempFolder.root
            // Even if gpu_clock is readable and gpu_busy has an out-of-range bogus value,
            // loadPercent MUST remain null and isAvailable MUST be false.
            writeSysfsFile(root, "kernel/gpu/gpu_clock", "400")
            writeSysfsFile(root, "kernel/gpu/gpu_busy", "145 %")
            writeSysfsFile(root, "class/kgsl/kgsl-3d0/gpu_busy_percentage", "-5 %")

            val probe = createProbe(root = root, scheduler = testScheduler)
            val snapshot = probe.probeHardware()

            assertFalse(snapshot.gpu.isAvailable)
            assertNull(snapshot.gpu.loadPercent)
            assertNull(snapshot.gpu.sourcePath)
            assertEquals(400, snapshot.gpu.clockMhz)

            val probedRelPaths = snapshot.sysfsProbes.map {
                it.path.removePrefix(root.invariantSeparatorsPath + "/")
            }
            assertTrue(probedRelPaths.contains("devices/system/cpu"))
            assertTrue(probedRelPaths.contains("kernel/gpu/gpu_clock"))
            assertTrue(probedRelPaths.contains("kernel/gpu/gpu_busy"))
            assertTrue(probedRelPaths.contains("class/misc/mali0/device/utilization"))
            assertTrue(probedRelPaths.contains("devices/platform/*.mali/utilization"))
            assertTrue(probedRelPaths.contains("devices/platform/mali.0/utilization"))
            assertTrue(probedRelPaths.contains("class/kgsl/kgsl-3d0/gpu_busy_percentage"))

            val probesByPath = snapshot.sysfsProbes.associateBy {
                it.path.removePrefix(root.invariantSeparatorsPath + "/")
            }
            assertEquals(SysfsAccessStatus.UNPARSEABLE, probesByPath["kernel/gpu/gpu_busy"]?.status)
            assertEquals(
                SysfsAccessStatus.UNPARSEABLE,
                probesByPath["class/kgsl/kgsl-3d0/gpu_busy_percentage"]?.status,
            )
            assertEquals(
                SysfsAccessStatus.NOT_FOUND,
                probesByPath["devices/platform/mali.0/utilization"]?.status,
            )
        }

    @Test
    fun `AndroidGameModeGateway handles API levels below 31, all API 31+ modes, and errors`() {
        val below31 = AndroidGameModeGateway(sdkInt = Build.VERSION_CODES.R) {
            error("Should not query GameManager below API 31")
        }.readGameModeStatus()
        assertEquals(GameModeType.UNAVAILABLE_API_BELOW_31, below31.mode)
        assertFalse(below31.apiSupported)

        val expectedModes = mapOf(
            GameManager.GAME_MODE_UNSUPPORTED to GameModeType.UNSUPPORTED,
            GameManager.GAME_MODE_STANDARD to GameModeType.STANDARD,
            GameManager.GAME_MODE_PERFORMANCE to GameModeType.PERFORMANCE,
            GameManager.GAME_MODE_BATTERY to GameModeType.BATTERY,
            GameManager.GAME_MODE_CUSTOM to GameModeType.CUSTOM,
        )
        for ((rawMode, expectedType) in expectedModes) {
            val status = AndroidGameModeGateway(sdkInt = Build.VERSION_CODES.TIRAMISU) {
                rawMode
            }.readGameModeStatus()
            assertEquals(expectedType, status.mode)
            assertTrue(status.apiSupported)
            assertTrue(status.detail.isNotBlank())
        }

        val nullService = AndroidGameModeGateway(sdkInt = Build.VERSION_CODES.S) { null }
            .readGameModeStatus()
        assertEquals(GameModeType.UNSUPPORTED, nullService.mode)
        assertFalse(nullService.apiSupported)

        val securityDenied = AndroidGameModeGateway(sdkInt = Build.VERSION_CODES.S) {
            throw SecurityException("denied")
        }.readGameModeStatus()
        assertEquals(GameModeType.UNSUPPORTED, securityDenied.mode)
        assertFalse(securityDenied.apiSupported)

        val missingClass = AndroidGameModeGateway(sdkInt = Build.VERSION_CODES.S) {
            throw NoClassDefFoundError("android/app/GameManager")
        }.readGameModeStatus()
        assertEquals(GameModeType.UNSUPPORTED, missingClass.mode)
        assertFalse(missingClass.apiSupported)
    }

    @Test
    fun `parseGpuLoadPercent and readCpuClusters validate boundaries cleanly`() = runTest {
        assertEquals(0f, SysfsHardwareProbe.parseGpuLoadPercent("0")!!, 0.001f)
        assertEquals(37f, SysfsHardwareProbe.parseGpuLoadPercent("37 %")!!, 0.001f)
        assertEquals(100f, SysfsHardwareProbe.parseGpuLoadPercent("100%")!!, 0.001f)
        assertEquals(42.5f, SysfsHardwareProbe.parseGpuLoadPercent(" 42.5 % ")!!, 0.001f)
        assertNull(SysfsHardwareProbe.parseGpuLoadPercent("-0.1"))
        assertNull(SysfsHardwareProbe.parseGpuLoadPercent("100.1"))
        assertNull(SysfsHardwareProbe.parseGpuLoadPercent("NaN"))
        assertNull(SysfsHardwareProbe.parseGpuLoadPercent("Infinity"))
        assertNull(SysfsHardwareProbe.parseGpuLoadPercent("unavailable"))
        assertNull(SysfsHardwareProbe.parseGpuLoadPercent(""))

        val root = tempFolder.root
        writeCpuCore(root, 0, curFreq = "1000000", maxFreq = "2000000", governor = "schedutil")
        val probe = createProbe(root = root, scheduler = testScheduler)

        val clusters = probe.readCpuClusters()
        assertEquals(1, clusters.size)
        assertEquals(2000, clusters[0].maxFreqMhz)
        assertNotNull(probe.readGameModeStatus())
        assertFalse(probe.readGpuTelemetry().isAvailable)
    }

    private fun createProbe(
        root: File,
        scheduler: TestCoroutineScheduler,
        gameModeStatus: GameModeStatus = GameModeStatus(
            mode = GameModeType.STANDARD,
            apiSupported = true,
            detail = "Android Game Mode: Standard.",
        ),
        clockMillis: () -> Long = { 1_000L },
    ): SysfsHardwareProbe = SysfsHardwareProbe(
        sysfsRoot = root,
        gameModeGateway = AndroidGameModeGateway(
            sdkInt = Build.VERSION_CODES.UPSIDE_DOWN_CAKE,
            gameModeLookup = {
                when (gameModeStatus.mode) {
                    GameModeType.UNSUPPORTED -> GameManager.GAME_MODE_UNSUPPORTED
                    GameModeType.STANDARD -> GameManager.GAME_MODE_STANDARD
                    GameModeType.PERFORMANCE -> GameManager.GAME_MODE_PERFORMANCE
                    GameModeType.BATTERY -> GameManager.GAME_MODE_BATTERY
                    GameModeType.CUSTOM -> GameManager.GAME_MODE_CUSTOM
                    GameModeType.UNAVAILABLE_API_BELOW_31 -> null
                }
            },
        ),
        dispatchers = testDispatchers(scheduler),
        clockMillis = clockMillis,
        sysfsFileReader = SysfsHardwareProbe.DefaultSysfsFileReader,
    )

    private fun testDispatchers(scheduler: TestCoroutineScheduler): DispatcherProvider {
        val dispatcher = StandardTestDispatcher(scheduler)
        return object : DispatcherProvider {
            override val main: CoroutineDispatcher = dispatcher
            override val io: CoroutineDispatcher = dispatcher
            override val default: CoroutineDispatcher = dispatcher
        }
    }

    private fun writeCpuCore(
        root: File,
        coreIndex: Int,
        curFreq: String?,
        maxFreq: String?,
        governor: String?,
    ) {
        val cpufreqDir = File(root, "devices/system/cpu/cpu$coreIndex/cpufreq")
        assertTrue(cpufreqDir.mkdirs())
        curFreq?.let { File(cpufreqDir, "scaling_cur_freq").writeText(it) }
        maxFreq?.let { File(cpufreqDir, "cpuinfo_max_freq").writeText(it) }
        governor?.let { File(cpufreqDir, "scaling_governor").writeText(it) }
    }

    private fun writeSysfsFile(root: File, relativePath: String, content: String) {
        val file = File(root, relativePath)
        file.parentFile?.mkdirs()
        file.writeText(content)
    }
}
