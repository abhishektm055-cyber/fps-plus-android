package com.frameboost.app.data.repository

import com.frameboost.app.data.local.dao.GameProfileDao
import com.frameboost.app.data.local.dao.SessionReportDao
import com.frameboost.app.data.local.entity.GameProfileEntity
import com.frameboost.app.data.local.entity.SessionReportEntity
import com.frameboost.app.domain.model.GameProfile
import com.frameboost.app.domain.model.PerformanceProfile
import com.frameboost.app.domain.model.SessionReport
import com.frameboost.app.util.DispatcherProvider
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestCoroutineScheduler
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.coroutines.CoroutineContext

/**
 * Unit tests verifying [RoomGameProfileRepository] and [RoomSessionReportRepository]
 * using lightweight in-memory fake DAOs and deterministic test dispatchers.
 */
class RoomRepositoriesTest {

    @Test
    fun `game profile repository upserts observes sorts updates and deletes profiles`() = runTest {
        val dispatchers = TestDispatcherProvider(testScheduler)
        val dao = FakeGameProfileDao()
        val repository = RoomGameProfileRepository(dao, dispatchers)

        val unpinnedRecent = GameProfile(
            packageName = "com.game.recent",
            displayName = "Zeta Racer",
            profile = PerformanceProfile.BALANCED,
            lastPlayedAtMillis = 2_000L,
        )
        val pinnedOlder = GameProfile(
            packageName = "com.game.pinned",
            displayName = "Omega Arena",
            profile = PerformanceProfile.MAX_PERFORMANCE,
            isPinned = true,
            lastPlayedAtMillis = 1_000L,
        )
        val unpinnedNeverPlayedAlpha = GameProfile(
            packageName = "com.game.alpha",
            displayName = "Alpha Tactics",
            profile = PerformanceProfile.BATTERY_SAVER,
            lastPlayedAtMillis = null,
        )
        val unpinnedNeverPlayedBeta = GameProfile(
            packageName = "com.game.beta",
            displayName = "beta Cards",
            profile = PerformanceProfile.BALANCED,
            lastPlayedAtMillis = null,
        )

        repository.upsertProfiles(
            listOf(
                unpinnedNeverPlayedBeta,
                unpinnedRecent,
                unpinnedNeverPlayedAlpha,
                pinnedOlder,
            ),
        )

        val ordered = repository.observeAllProfiles().first()
        assertEquals(
            listOf(
                "com.game.pinned",
                "com.game.recent",
                "com.game.alpha",
                "com.game.beta",
            ),
            ordered.map { it.packageName },
        )

        repository.updateProfilePreset(
            packageName = "com.game.alpha",
            profile = PerformanceProfile.MAX_PERFORMANCE,
            updatedAtMillis = 5_000L,
        )
        repository.markPlayed(packageName = "com.game.alpha", timestampMillis = 9_000L)

        val updatedAlpha = repository.getProfile("com.game.alpha")
        assertEquals(PerformanceProfile.MAX_PERFORMANCE, updatedAlpha?.profile)
        assertEquals(5_000L, updatedAlpha?.updatedAtMillis)
        assertEquals(9_000L, updatedAlpha?.lastPlayedAtMillis)
        assertEquals(updatedAlpha, repository.observeProfile("com.game.alpha").first())

        val singleNew = GameProfile(
            packageName = "com.game.new",
            displayName = "New Game",
            isUserAdded = true,
        )
        repository.upsertProfile(singleNew)
        assertEquals(singleNew, repository.getProfile("com.game.new"))

        repository.deleteProfile("com.game.new")
        assertNull(repository.getProfile("com.game.new"))
        assertNull(repository.observeProfile("com.game.new").first())
        assertTrue(dispatchers.ioDispatcher.dispatchCount > 0)
    }

    @Test
    fun `game profile repository skips dao batch write on empty list`() = runTest {
        val dispatchers = TestDispatcherProvider(testScheduler)
        val dao = FakeGameProfileDao()
        val repository = RoomGameProfileRepository(dao, dispatchers)

        repository.upsertProfiles(emptyList())

        assertEquals(0, dao.upsertAllCallCount)
        assertEquals(0, dispatchers.ioDispatcher.dispatchCount)
    }

    @Test
    fun `session report repository inserts queries filters and clears reports`() = runTest {
        val dispatchers = TestDispatcherProvider(testScheduler)
        val dao = FakeSessionReportDao()
        val repository = RoomSessionReportRepository(dao, dispatchers)

        assertNull(repository.observeLatestReport().first())

        val olderId = repository.insertReport(
            createReport(
                packageName = "com.game.a",
                gameName = "Game A",
                startedAtMillis = 1_000L,
                endedAtMillis = 2_000L,
                avgFps = 55.0f,
            ),
        )
        val newerOtherId = repository.insertReport(
            createReport(
                packageName = "com.game.b",
                gameName = "Game B",
                startedAtMillis = 3_000L,
                endedAtMillis = 4_500L,
                avgFps = 59.5f,
            ),
        )
        val newestGameAId = repository.insertReport(
            createReport(
                packageName = "com.game.a",
                gameName = "Game A",
                startedAtMillis = 5_000L,
                endedAtMillis = 8_000L,
                avgFps = 60.0f,
            ),
        )

        val fetched = repository.getReportById(newerOtherId)
        assertEquals(newerOtherId, fetched?.id)
        assertEquals("com.game.b", fetched?.packageName)
        assertEquals(1_500L, fetched?.durationMillis)

        val allReports = repository.observeAllReports().first()
        assertEquals(listOf(newestGameAId, newerOtherId, olderId), allReports.map { it.id })

        val gameAReports = repository.observeReportsForGame("com.game.a").first()
        assertEquals(listOf(newestGameAId, olderId), gameAReports.map { it.id })

        assertEquals(newestGameAId, repository.observeLatestReport().first()?.id)

        repository.deleteReport(newestGameAId)
        assertNull(repository.getReportById(newestGameAId))
        assertEquals(newerOtherId, repository.observeLatestReport().first()?.id)

        repository.clearAllReports()
        assertEquals(emptyList<SessionReport>(), repository.observeAllReports().first())
        assertNull(repository.observeLatestReport().first())
        assertTrue(dispatchers.ioDispatcher.dispatchCount > 0)
    }

    private fun createReport(
        packageName: String,
        gameName: String,
        startedAtMillis: Long,
        endedAtMillis: Long,
        avgFps: Float,
    ): SessionReport = SessionReport(
        packageName = packageName,
        gameName = gameName,
        profileUsed = PerformanceProfile.BALANCED,
        startedAtMillis = startedAtMillis,
        endedAtMillis = endedAtMillis,
        avgFps = avgFps,
        onePercentLowFps = avgFps - 6.0f,
        minTempCelsius = 33.0f,
        maxTempCelsius = 40.5f,
        batteryStartPercent = 85,
        batteryEndPercent = 80,
        batteryDrainPercent = 5,
        avgRamUsedMb = 2800,
        peakRamUsedMb = 3100,
        ramFreedBeforeLaunchMb = 350,
        thermalThrottled = false,
        fpsSamples = listOf(avgFps, avgFps - 1.0f),
        tempSamplesCelsius = listOf(33.0f, 40.5f),
    )

    private class TrackingDispatcher(
        private val delegate: CoroutineDispatcher,
    ) : CoroutineDispatcher() {
        var dispatchCount: Int = 0
            private set

        override fun isDispatchNeeded(context: CoroutineContext): Boolean = true

        override fun dispatch(context: CoroutineContext, block: Runnable) {
            dispatchCount++
            delegate.dispatch(context, block)
        }
    }

    private class TestDispatcherProvider(
        scheduler: TestCoroutineScheduler,
    ) : DispatcherProvider {
        private val baseDispatcher = StandardTestDispatcher(scheduler)
        val ioDispatcher = TrackingDispatcher(baseDispatcher)

        override val main: CoroutineDispatcher = baseDispatcher
        override val io: CoroutineDispatcher = ioDispatcher
        override val default: CoroutineDispatcher = baseDispatcher
    }

    private class FakeGameProfileDao : GameProfileDao {
        private val state = MutableStateFlow<Map<String, GameProfileEntity>>(emptyMap())
        var upsertAllCallCount: Int = 0
            private set

        private val ordering = compareByDescending<GameProfileEntity> { it.isPinned }
            .thenByDescending { it.lastPlayedAtMillis != null }
            .thenByDescending { it.lastPlayedAtMillis ?: 0L }
            .thenBy(String.CASE_INSENSITIVE_ORDER) { it.displayName }

        override fun observeAll(): Flow<List<GameProfileEntity>> =
            state.map { map -> map.values.sortedWith(ordering) }

        override fun observeByPackage(packageName: String): Flow<GameProfileEntity?> =
            state.map { map -> map[packageName] }

        override suspend fun getByPackage(packageName: String): GameProfileEntity? =
            state.value[packageName]

        override suspend fun upsert(profile: GameProfileEntity) {
            state.value = state.value + (profile.packageName to profile)
        }

        override suspend fun upsertAll(profiles: List<GameProfileEntity>) {
            upsertAllCallCount++
            val updated = state.value.toMutableMap()
            profiles.forEach { entity -> updated[entity.packageName] = entity }
            state.value = updated
        }

        override suspend fun updateProfilePreset(
            packageName: String,
            profile: PerformanceProfile,
            updatedAtMillis: Long,
        ) {
            val existing = state.value[packageName] ?: return
            state.value = state.value + (
                packageName to existing.copy(
                    profile = profile,
                    updatedAtMillis = updatedAtMillis,
                )
            )
        }

        override suspend fun updateLastPlayed(packageName: String, timestampMillis: Long) {
            val existing = state.value[packageName] ?: return
            state.value = state.value + (
                packageName to existing.copy(lastPlayedAtMillis = timestampMillis)
            )
        }

        override suspend fun deleteByPackage(packageName: String) {
            state.value = state.value - packageName
        }
    }

    private class FakeSessionReportDao : SessionReportDao {
        private val state = MutableStateFlow<List<SessionReportEntity>>(emptyList())
        private var nextId: Long = 1L

        private val ordering = compareByDescending<SessionReportEntity> { it.startedAtMillis }
            .thenByDescending { it.id }

        override fun observeAll(): Flow<List<SessionReportEntity>> =
            state.map { list -> list.sortedWith(ordering) }

        override fun observeByPackage(packageName: String): Flow<List<SessionReportEntity>> =
            state.map { list ->
                list.filter { it.packageName == packageName }.sortedWith(ordering)
            }

        override fun observeLatest(): Flow<SessionReportEntity?> =
            observeAll().map { it.firstOrNull() }

        override suspend fun getById(id: Long): SessionReportEntity? =
            state.value.firstOrNull { it.id == id }

        override suspend fun insert(report: SessionReportEntity): Long {
            val assignedId = if (report.id == 0L) nextId++ else report.id
            val stored = report.copy(id = assignedId)
            state.value = state.value.filterNot { it.id == assignedId } + stored
            return assignedId
        }

        override suspend fun deleteById(id: Long) {
            state.value = state.value.filterNot { it.id == id }
        }

        override suspend fun deleteAll() {
            state.value = emptyList()
        }
    }
}
