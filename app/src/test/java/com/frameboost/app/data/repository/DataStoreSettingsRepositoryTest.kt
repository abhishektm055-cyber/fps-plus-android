package com.frameboost.app.data.repository

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import com.frameboost.app.data.local.preferences.SettingsDataStore
import com.frameboost.app.domain.model.AppSettings
import com.frameboost.app.util.DispatcherProvider
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.io.IOException

/**
 * Pure JVM JUnit4 tests for [DataStoreSettingsRepository] and [SettingsDataStore]
 * using real Jetpack [PreferenceDataStoreFactory] backed by [TemporaryFolder].
 */
class DataStoreSettingsRepositoryTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun `fresh datastore emits default AppSettings`() = runTest {
        val (_, repository) = createSubject()

        assertEquals(AppSettings(), repository.getSettings())
        assertEquals(AppSettings(), repository.observeSettings().first())
    }

    @Test
    fun `setters persist and expose updated AppSettings fields`() = runTest {
        val (settingsDataStore, repository) = createSubject()

        repository.setThermalThresholdCelsius(47.5f)
        repository.setAutoLowerBrightnessOnThermal(false)
        repository.setOverlayEnabled(false)
        repository.setOverlayExpandedByDefault(true)
        repository.setOnboardingCompleted(true)
        repository.setAdvancedModeEnabled(true)
        repository.setDefaultAnimationScale(0.25f)
        settingsDataStore.setAutoRevertResolutionSeconds(30)

        val actual = repository.getSettings()
        assertEquals(47.5f, actual.thermalThresholdCelsius, 0.0001f)
        assertFalse(actual.autoLowerBrightnessOnThermal)
        assertFalse(actual.overlayEnabled)
        assertTrue(actual.overlayExpandedByDefault)
        assertTrue(actual.onboardingCompleted)
        assertTrue(actual.advancedModeEnabled)
        assertEquals(0.25f, actual.defaultAnimationScale, 0.0001f)
        assertEquals(30, actual.autoRevertResolutionSeconds)
        assertEquals(actual, repository.observeSettings().first())
    }

    @Test
    fun `numeric settings clamp out-of-range and NaN values safely`() = runTest {
        val (settingsDataStore, repository) = createSubject()

        repository.setThermalThresholdCelsius(10.0f)
        repository.setDefaultAnimationScale(-2.0f)
        settingsDataStore.setAutoRevertResolutionSeconds(1)
        var settings = repository.getSettings()
        assertEquals(SettingsDataStore.MIN_THERMAL_THRESHOLD_CELSIUS, settings.thermalThresholdCelsius, 0.0001f)
        assertEquals(SettingsDataStore.MIN_ANIMATION_SCALE, settings.defaultAnimationScale, 0.0001f)
        assertEquals(SettingsDataStore.MIN_AUTO_REVERT_RESOLUTION_SECONDS, settings.autoRevertResolutionSeconds)

        repository.setThermalThresholdCelsius(90.0f)
        repository.setDefaultAnimationScale(3.5f)
        settingsDataStore.setAutoRevertResolutionSeconds(600)
        settings = repository.getSettings()
        assertEquals(SettingsDataStore.MAX_THERMAL_THRESHOLD_CELSIUS, settings.thermalThresholdCelsius, 0.0001f)
        assertEquals(SettingsDataStore.MAX_ANIMATION_SCALE, settings.defaultAnimationScale, 0.0001f)
        assertEquals(SettingsDataStore.MAX_AUTO_REVERT_RESOLUTION_SECONDS, settings.autoRevertResolutionSeconds)

        repository.setThermalThresholdCelsius(Float.NaN)
        repository.setDefaultAnimationScale(Float.NaN)
        settings = repository.getSettings()
        assertEquals(AppSettings().thermalThresholdCelsius, settings.thermalThresholdCelsius, 0.0001f)
        assertEquals(AppSettings().defaultAnimationScale, settings.defaultAnimationScale, 0.0001f)
    }

    @Test
    fun `persisted preferences survive DataStore recreation on same file`() = runTest {
        val file = File(tempFolder.newFolder(), "persisted_settings.preferences_pb")
        val testDispatcher = StandardTestDispatcher(testScheduler)

        val firstScope = CoroutineScope(testDispatcher + SupervisorJob())
        val firstDataStore = PreferenceDataStoreFactory.create(
            scope = firstScope,
            produceFile = { file },
        )
        val firstRepo = DataStoreSettingsRepository(
            settingsDataStore = SettingsDataStore(firstDataStore),
            dispatchers = TestDispatcherProvider(testDispatcher),
        )
        firstRepo.setThermalThresholdCelsius(44.0f)
        firstRepo.setOnboardingCompleted(true)
        firstRepo.setAdvancedModeEnabled(true)
        firstScope.cancel()
        firstScope.coroutineContext[Job]?.join()

        val secondScope = CoroutineScope(testDispatcher + SupervisorJob())
        try {
            val secondDataStore = PreferenceDataStoreFactory.create(
                scope = secondScope,
                produceFile = { file },
            )
            val secondRepo = DataStoreSettingsRepository(
                settingsDataStore = SettingsDataStore(secondDataStore),
                dispatchers = TestDispatcherProvider(testDispatcher),
            )

            val loaded = secondRepo.getSettings()
            assertEquals(44.0f, loaded.thermalThresholdCelsius, 0.0001f)
            assertTrue(loaded.onboardingCompleted)
            assertTrue(loaded.advancedModeEnabled)
        } finally {
            secondScope.cancel()
            secondScope.coroutineContext[Job]?.join()
        }
    }

    @Test
    fun `corrupted out-of-range raw preferences are clamped on read`() = runTest {
        val file = File(tempFolder.newFolder(), "raw_bounds.preferences_pb")
        val dataStore = PreferenceDataStoreFactory.create(
            scope = backgroundScope,
            produceFile = { file },
        )
        dataStore.edit { prefs ->
            prefs[SettingsDataStore.Keys.THERMAL_THRESHOLD_CELSIUS] = 120.0f
            prefs[SettingsDataStore.Keys.DEFAULT_ANIMATION_SCALE] = -0.5f
            prefs[SettingsDataStore.Keys.AUTO_REVERT_RESOLUTION_SECONDS] = 999
        }
        val repository = DataStoreSettingsRepository(
            settingsDataStore = SettingsDataStore(dataStore),
            dispatchers = TestDispatcherProvider(StandardTestDispatcher(testScheduler)),
        )

        val settings = repository.getSettings()
        assertEquals(SettingsDataStore.MAX_THERMAL_THRESHOLD_CELSIUS, settings.thermalThresholdCelsius, 0.0001f)
        assertEquals(SettingsDataStore.MIN_ANIMATION_SCALE, settings.defaultAnimationScale, 0.0001f)
        assertEquals(SettingsDataStore.MAX_AUTO_REVERT_RESOLUTION_SECONDS, settings.autoRevertResolutionSeconds)
    }

    @Test
    fun `settingsDataStore recovers from IOException by falling back to defaults`() = runTest {
        val failingDataStore = object : DataStore<Preferences> {
            override val data: Flow<Preferences> = flow {
                throw IOException("Simulated disk read failure")
            }

            override suspend fun updateData(
                transform: suspend (t: Preferences) -> Preferences,
            ): Preferences = emptyPreferences()
        }
        val testDispatcher = StandardTestDispatcher(testScheduler)
        val repository = DataStoreSettingsRepository(
            settingsDataStore = SettingsDataStore(failingDataStore),
            dispatchers = TestDispatcherProvider(testDispatcher),
        )

        assertEquals(AppSettings(), repository.getSettings())
    }

    private fun TestScope.createSubject(): Pair<SettingsDataStore, DataStoreSettingsRepository> {
        val file = File(tempFolder.newFolder(), "settings.preferences_pb")
        val dataStore = PreferenceDataStoreFactory.create(
            scope = backgroundScope,
            produceFile = { file },
        )
        val settingsDataStore = SettingsDataStore(dataStore)
        val dispatcher = StandardTestDispatcher(testScheduler)
        val repository = DataStoreSettingsRepository(
            settingsDataStore = settingsDataStore,
            dispatchers = TestDispatcherProvider(dispatcher),
        )
        return settingsDataStore to repository
    }

    private class TestDispatcherProvider(
        private val dispatcher: CoroutineDispatcher,
    ) : DispatcherProvider {
        override val main: CoroutineDispatcher get() = dispatcher
        override val io: CoroutineDispatcher get() = dispatcher
        override val default: CoroutineDispatcher get() = dispatcher
    }
}
