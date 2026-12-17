package com.frameboost.app.data.local

import android.database.sqlite.SQLiteDatabase
import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import java.io.File
import com.frameboost.app.data.local.dao.GameProfileDao
import com.frameboost.app.data.local.dao.SessionReportDao
import com.frameboost.app.data.local.entity.GameProfileEntity
import com.frameboost.app.data.local.entity.SessionReportEntity
import com.frameboost.app.domain.model.PerformanceProfile
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Instrumentation tests verifying Room schema, type converters, and SQL queries
 * for [GameProfileDao] and [SessionReportDao] against an in-memory SQLite database.
 */
@RunWith(AndroidJUnit4::class)
class FrameBoostDaoTest {

    private lateinit var database: FrameBoostDatabase
    private lateinit var gameProfileDao: GameProfileDao
    private lateinit var sessionReportDao: SessionReportDao

    @Before
    fun setUp() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        database = Room.inMemoryDatabaseBuilder(
            context,
            FrameBoostDatabase::class.java,
        )
            .allowMainThreadQueries()
            .build()
        gameProfileDao = database.gameProfileDao()
        sessionReportDao = database.sessionReportDao()
    }

    @After
    fun tearDown() {
        database.close()
    }

    @Test
    fun gameProfileDao_upsertQueryOrderUpdateAndDelete() = runBlocking {
        val pinnedOlder = GameProfileEntity(
            packageName = "com.test.pinned",
            displayName = "Zeta Pinned",
            profile = PerformanceProfile.MAX_PERFORMANCE,
            isPinned = true,
            lastPlayedAtMillis = 1_000L,
            updatedAtMillis = 1_000L,
        )
        val recentUnpinned = GameProfileEntity(
            packageName = "com.test.recent",
            displayName = "Beta Recent",
            profile = PerformanceProfile.BALANCED,
            isPinned = false,
            lastPlayedAtMillis = 5_000L,
            updatedAtMillis = 5_000L,
        )
        val unplayedAlpha = GameProfileEntity(
            packageName = "com.test.alpha",
            displayName = "alpha Unplayed",
            profile = PerformanceProfile.BATTERY_SAVER,
            isPinned = false,
            lastPlayedAtMillis = null,
            updatedAtMillis = 2_000L,
        )
        val unplayedGamma = GameProfileEntity(
            packageName = "com.test.gamma",
            displayName = "Gamma Unplayed",
            profile = PerformanceProfile.BALANCED,
            isPinned = false,
            lastPlayedAtMillis = null,
            updatedAtMillis = 2_000L,
        )

        gameProfileDao.upsertAll(
            listOf(unplayedGamma, recentUnpinned, unplayedAlpha, pinnedOlder),
        )

        val ordered = gameProfileDao.observeAll().first()
        assertEquals(
            listOf(
                "com.test.pinned",
                "com.test.recent",
                "com.test.alpha",
                "com.test.gamma",
            ),
            ordered.map { it.packageName },
        )

        gameProfileDao.upsert(
            pinnedOlder.copy(
                displayName = "Zeta Pinned Updated",
                brightnessOverride = 200,
            ),
        )
        val updated = gameProfileDao.getByPackage("com.test.pinned")
        assertNotNull(updated)
        assertEquals("Zeta Pinned Updated", updated?.displayName)
        assertEquals(200, updated?.brightnessOverride)
        assertEquals(updated, gameProfileDao.observeByPackage("com.test.pinned").first())

        gameProfileDao.updateProfilePreset(
            packageName = "com.test.alpha",
            profile = PerformanceProfile.MAX_PERFORMANCE,
            updatedAtMillis = 9_000L,
        )
        gameProfileDao.updateLastPlayed(
            packageName = "com.test.alpha",
            timestampMillis = 10_000L,
        )

        val alphaAfterUpdate = gameProfileDao.getByPackage("com.test.alpha")
        assertEquals(PerformanceProfile.MAX_PERFORMANCE, alphaAfterUpdate?.profile)
        assertEquals(9_000L, alphaAfterUpdate?.updatedAtMillis)
        assertEquals(10_000L, alphaAfterUpdate?.lastPlayedAtMillis)

        gameProfileDao.deleteByPackage("com.test.gamma")
        assertNull(gameProfileDao.getByPackage("com.test.gamma"))
        assertNull(gameProfileDao.observeByPackage("com.test.gamma").first())
    }

    @Test
    fun sessionReportDao_insertQueryFilterLatestAndDelete() = runBlocking {
        assertNull(sessionReportDao.observeLatest().first())

        val firstId = sessionReportDao.insert(
            createReportEntity(
                packageName = "com.test.game1",
                gameName = "Game One",
                profile = PerformanceProfile.BALANCED,
                startedAtMillis = 1_000L,
                endedAtMillis = 2_000L,
                fpsSamples = listOf(58.0f, 59.5f),
                tempSamples = listOf(34.0f, 36.0f),
            ),
        )
        val secondId = sessionReportDao.insert(
            createReportEntity(
                packageName = "com.test.game2",
                gameName = "Game Two",
                profile = PerformanceProfile.MAX_PERFORMANCE,
                startedAtMillis = 3_000L,
                endedAtMillis = 4_000L,
                fpsSamples = listOf(60.0f, 59.8f),
                tempSamples = listOf(35.0f, 38.5f),
            ),
        )
        val thirdId = sessionReportDao.insert(
            createReportEntity(
                packageName = "com.test.game1",
                gameName = "Game One",
                profile = PerformanceProfile.BATTERY_SAVER,
                startedAtMillis = 5_000L,
                endedAtMillis = 7_000L,
                fpsSamples = listOf(45.0f, 44.5f),
                tempSamples = listOf(32.5f, 34.0f),
            ),
        )

        assertTrue(firstId > 0L)
        assertTrue(secondId > firstId)
        assertTrue(thirdId > secondId)

        val fetchedThird = sessionReportDao.getById(thirdId)
        assertNotNull(fetchedThird)
        assertEquals(PerformanceProfile.BATTERY_SAVER, fetchedThird?.profileUsed)
        assertEquals(listOf(45.0f, 44.5f), fetchedThird?.fpsSamples)
        assertEquals(listOf(32.5f, 34.0f), fetchedThird?.tempSamplesCelsius)

        val all = sessionReportDao.observeAll().first()
        assertEquals(listOf(thirdId, secondId, firstId), all.map { it.id })

        val game1Only = sessionReportDao.observeByPackage("com.test.game1").first()
        assertEquals(listOf(thirdId, firstId), game1Only.map { it.id })

        assertEquals(thirdId, sessionReportDao.observeLatest().first()?.id)

        sessionReportDao.deleteById(thirdId)
        assertNull(sessionReportDao.getById(thirdId))
        assertEquals(secondId, sessionReportDao.observeLatest().first()?.id)

        sessionReportDao.deleteAll()
        assertEquals(emptyList<SessionReportEntity>(), sessionReportDao.observeAll().first())
        assertNull(sessionReportDao.observeLatest().first())
    }

    @Test
    fun migration1To2_preservesExistingProfilesAndSessionReports() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val dbFile: File = context.getDatabasePath("migration_test_v1_v2.db")
        dbFile.delete()
        dbFile.parentFile?.mkdirs()

        // Create and populate authentic Room v1 schema
        SQLiteDatabase.openOrCreateDatabase(dbFile, null).use { sqlite ->
            sqlite.execSQL(
                "CREATE TABLE IF NOT EXISTS `game_profiles` (`packageName` TEXT NOT NULL, `displayName` TEXT NOT NULL, `profile` TEXT NOT NULL, `isUserAdded` INTEGER NOT NULL, `isPinned` INTEGER NOT NULL, `brightnessOverride` INTEGER, `enableDndOverride` INTEGER, `keepScreenOnOverride` INTEGER, `killBackgroundAppsOverride` INTEGER, `autoOverlayOverride` INTEGER, `animationScaleOverride` REAL, `resolutionScalePercentOverride` INTEGER, `usePerformanceGameModeOverride` INTEGER, `lastPlayedAtMillis` INTEGER, `updatedAtMillis` INTEGER NOT NULL, PRIMARY KEY(`packageName`))",
            )
            sqlite.execSQL(
                "CREATE TABLE IF NOT EXISTS `session_reports` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `packageName` TEXT NOT NULL, `gameName` TEXT NOT NULL, `profileUsed` TEXT NOT NULL, `startedAtMillis` INTEGER NOT NULL, `endedAtMillis` INTEGER NOT NULL, `avgFps` REAL NOT NULL, `onePercentLowFps` REAL NOT NULL, `minTempCelsius` REAL NOT NULL, `maxTempCelsius` REAL NOT NULL, `batteryStartPercent` INTEGER NOT NULL, `batteryEndPercent` INTEGER NOT NULL, `batteryDrainPercent` INTEGER NOT NULL, `avgRamUsedMb` INTEGER NOT NULL, `peakRamUsedMb` INTEGER NOT NULL, `ramFreedBeforeLaunchMb` INTEGER NOT NULL, `thermalThrottled` INTEGER NOT NULL, `fpsSamples` TEXT NOT NULL, `tempSamplesCelsius` TEXT NOT NULL)",
            )
            sqlite.execSQL("CREATE INDEX IF NOT EXISTS `index_session_reports_packageName` ON `session_reports` (`packageName`)")
            sqlite.execSQL("CREATE INDEX IF NOT EXISTS `index_session_reports_startedAtMillis` ON `session_reports` (`startedAtMillis`)")
            sqlite.execSQL("CREATE INDEX IF NOT EXISTS `index_session_reports_profileUsed` ON `session_reports` (`profileUsed`)")

            sqlite.execSQL(
                "INSERT INTO `game_profiles` VALUES ('com.v1.game', 'Legacy Game', 'BALANCED', 0, 1, NULL, NULL, NULL, NULL, NULL, NULL, 80, NULL, 1000, 2000)",
            )
            sqlite.execSQL(
                "INSERT INTO `session_reports` VALUES (1, 'com.v1.game', 'Legacy Game', 'BALANCED', 1000, 61000, 58.0, 49.0, 31.0, 34.0, 80, 78, 2, 3200, 3400, 120, 0, '58.0,58.0', '31.0,34.0')",
            )
            sqlite.version = 1
        }

        val migratedDb = Room.databaseBuilder(
            context,
            FrameBoostDatabase::class.java,
            dbFile.name,
        )
            .addMigrations(FrameBoostDatabase.MIGRATION_1_2)
            .allowMainThreadQueries()
            .build()

        try {
            val profile = migratedDb.gameProfileDao().getByPackage("com.v1.game")
            assertNotNull(profile)
            assertEquals("Legacy Game", profile?.displayName)
            assertEquals(80, profile?.resolutionScalePercentOverride)
            assertNull(profile?.superBoostOverride)

            val report = migratedDb.sessionReportDao().getById(1L)
            assertNotNull(report)
            assertEquals("com.v1.game", report?.packageName)
            assertEquals(58.0f, report?.avgFps)
            assertEquals(0, report?.fpsAvailableSamplesCount)
            assertEquals(emptyList<Float>(), report?.frameTimeSamplesMs)
        } finally {
            migratedDb.close()
            dbFile.delete()
        }
    }

    private fun createReportEntity(
        packageName: String,
        gameName: String,
        profile: PerformanceProfile,
        startedAtMillis: Long,
        endedAtMillis: Long,
        fpsSamples: List<Float>,
        tempSamples: List<Float>,
    ): SessionReportEntity = SessionReportEntity(
        packageName = packageName,
        gameName = gameName,
        profileUsed = profile,
        startedAtMillis = startedAtMillis,
        endedAtMillis = endedAtMillis,
        avgFps = fpsSamples.average().toFloat(),
        onePercentLowFps = (fpsSamples.minOrNull() ?: 0f),
        minTempCelsius = (tempSamples.minOrNull() ?: 0f),
        maxTempCelsius = (tempSamples.maxOrNull() ?: 0f),
        batteryStartPercent = 90,
        batteryEndPercent = 86,
        batteryDrainPercent = 4,
        avgRamUsedMb = 2900,
        peakRamUsedMb = 3200,
        ramFreedBeforeLaunchMb = 400,
        thermalThrottled = false,
        fpsSamples = fpsSamples,
        tempSamplesCelsius = tempSamples,
    )
}
