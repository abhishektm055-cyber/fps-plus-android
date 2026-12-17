package com.frameboost.app.domain.usecase

import com.frameboost.app.domain.model.BrightnessState
import com.frameboost.app.domain.model.StorageHealth
import com.frameboost.app.domain.model.SystemPromptType
import com.frameboost.app.domain.optimizer.DeviceConditionGateway
import com.frameboost.app.domain.optimizer.DndControllerGateway
import com.frameboost.app.domain.optimizer.StorageInspectorGateway
import com.frameboost.app.domain.optimizer.SystemSettingsGateway
import com.frameboost.app.util.DispatcherProvider
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestCoroutineScheduler
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Pure JVM JUnit4 tests for [CheckPreLaunchConditionsUseCase].
 */
class CheckPreLaunchConditionsUseCaseTest {

    @Test
    fun `emits honest Battery Saver prompt when Battery Saver is active`() = runTest {
        val deviceGateway = FakeDeviceConditionGateway(batterySaverEnabled = true)
        val useCase = createUseCase(
            scheduler = testScheduler,
            deviceConditionGateway = deviceGateway,
        )

        val result = useCase()

        assertTrue(result.batterySaverActive)
        assertFalse(result.backgroundSyncActive)
        assertEquals(listOf(SystemPromptType.BATTERY_SAVER_ACTIVE), result.prompts.map { it.type })
        val prompt = result.prompts.single()
        assertTrue(prompt.message.contains("does not disable it automatically", ignoreCase = true))
        assertEquals(0, deviceGateway.mutationCalls)
    }

    @Test
    fun `emits honest Master Sync prompt when background auto-sync is enabled`() = runTest {
        val deviceGateway = FakeDeviceConditionGateway(masterSyncEnabled = true)
        val useCase = createUseCase(
            scheduler = testScheduler,
            deviceConditionGateway = deviceGateway,
        )

        val result = useCase()

        assertFalse(result.batterySaverActive)
        assertTrue(result.backgroundSyncActive)
        assertEquals(listOf(SystemPromptType.BACKGROUND_SYNC_ACTIVE), result.prompts.map { it.type })
        val prompt = result.prompts.single()
        assertTrue(prompt.message.contains("will not alter sync silently", ignoreCase = true))
    }

    @Test
    fun `emits low storage warning when free storage is strictly below 15 percent`() = runTest {
        val lowStorage = StorageHealth.fromBytes(
            totalBytes = 100_000_000_000L,
            availableBytes = 14_500_000_000L,
        )
        val useCase = createUseCase(
            scheduler = testScheduler,
            storageInspectorGateway = FakeStorageInspectorGateway(storageHealth = lowStorage),
        )

        val result = useCase()

        assertTrue(result.storageHealth.isLowStorage)
        assertEquals(14.5f, result.storageHealth.freePercent, 0.01f)
        assertEquals(listOf(SystemPromptType.LOW_STORAGE_WARNING), result.prompts.map { it.type })
        assertTrue(result.prompts.single().message.contains("14.5%"))
    }

    @Test
    fun `returns empty prompts and accurate flags on healthy device conditions`() = runTest {
        val boundaryHealthyStorage = StorageHealth.fromBytes(
            totalBytes = 100_000_000_000L,
            availableBytes = 15_000_000_000L,
        )
        val useCase = createUseCase(
            scheduler = testScheduler,
            storageInspectorGateway = FakeStorageInspectorGateway(storageHealth = boundaryHealthyStorage),
            deviceConditionGateway = FakeDeviceConditionGateway(
                batterySaverEnabled = false,
                masterSyncEnabled = false,
                overlayPermission = true,
                postNotificationsPermission = false,
            ),
            systemSettingsGateway = FakeSystemSettingsGateway(writeSettingsAccess = false),
            dndControllerGateway = FakeDndControllerGateway(policyAccess = true),
        )

        val result = useCase()

        assertFalse(result.storageHealth.isLowStorage)
        assertFalse(result.batterySaverActive)
        assertFalse(result.backgroundSyncActive)
        assertTrue(result.hasDndAccess)
        assertFalse(result.hasWriteSettingsAccess)
        assertTrue(result.hasOverlayAccess)
        assertFalse(result.hasPostNotificationsAccess)
        assertTrue(result.prompts.isEmpty())
    }

    @Test
    fun `emits all three prompts together when Battery Saver Sync and low storage all apply`() = runTest {
        val lowStorage = StorageHealth.fromBytes(
            totalBytes = 64_000_000_000L,
            availableBytes = 6_400_000_000L,
        )
        val useCase = createUseCase(
            scheduler = testScheduler,
            storageInspectorGateway = FakeStorageInspectorGateway(storageHealth = lowStorage),
            deviceConditionGateway = FakeDeviceConditionGateway(
                batterySaverEnabled = true,
                masterSyncEnabled = true,
            ),
        )

        val result = useCase()

        assertEquals(
            listOf(
                SystemPromptType.BATTERY_SAVER_ACTIVE,
                SystemPromptType.BACKGROUND_SYNC_ACTIVE,
                SystemPromptType.LOW_STORAGE_WARNING,
            ),
            result.prompts.map { it.type },
        )
    }

    private fun createUseCase(
        scheduler: TestCoroutineScheduler,
        storageInspectorGateway: StorageInspectorGateway = FakeStorageInspectorGateway(),
        deviceConditionGateway: DeviceConditionGateway = FakeDeviceConditionGateway(),
        systemSettingsGateway: SystemSettingsGateway = FakeSystemSettingsGateway(),
        dndControllerGateway: DndControllerGateway = FakeDndControllerGateway(),
    ): CheckPreLaunchConditionsUseCase = CheckPreLaunchConditionsUseCase(
        storageInspectorGateway = storageInspectorGateway,
        deviceConditionGateway = deviceConditionGateway,
        systemSettingsGateway = systemSettingsGateway,
        dndControllerGateway = dndControllerGateway,
        dispatcherProvider = TestDispatcherProvider(StandardTestDispatcher(scheduler)),
    )

    private class FakeStorageInspectorGateway(
        private val storageHealth: StorageHealth = StorageHealth.fromBytes(
            totalBytes = 100_000_000_000L,
            availableBytes = 50_000_000_000L,
        ),
    ) : StorageInspectorGateway {
        override suspend fun clearOwnCache(): Long = 0L
        override suspend fun getStorageHealth(): StorageHealth = storageHealth
    }

    private class FakeDeviceConditionGateway(
        private val batterySaverEnabled: Boolean = false,
        private val masterSyncEnabled: Boolean = false,
        private val overlayPermission: Boolean = true,
        private val postNotificationsPermission: Boolean = true,
    ) : DeviceConditionGateway {
        var mutationCalls: Int = 0
            private set

        override fun isBatterySaverEnabled(): Boolean = batterySaverEnabled
        override fun isMasterSyncEnabled(): Boolean = masterSyncEnabled
        override fun hasOverlayPermission(): Boolean = overlayPermission
        override fun hasPostNotificationsPermission(): Boolean = postNotificationsPermission
    }

    private class FakeSystemSettingsGateway(
        private val writeSettingsAccess: Boolean = true,
    ) : SystemSettingsGateway {
        override fun hasWriteSettingsPermission(): Boolean = writeSettingsAccess
        override suspend fun getCurrentBrightness(): BrightnessState? = null
        override suspend fun applyBrightness(level: Int): Boolean = false
        override suspend fun restoreBrightness(state: BrightnessState): Boolean = false
    }

    private class FakeDndControllerGateway(
        private val policyAccess: Boolean = true,
    ) : DndControllerGateway {
        override fun hasPolicyAccess(): Boolean = policyAccess
        override suspend fun getCurrentInterruptionFilter(): Int? = null
        override suspend fun enableGamingDnd(): Boolean = false
        override suspend fun restoreInterruptionFilter(filter: Int): Boolean = false
    }

    private class TestDispatcherProvider(
        private val dispatcher: CoroutineDispatcher,
    ) : DispatcherProvider {
        override val main: CoroutineDispatcher get() = dispatcher
        override val io: CoroutineDispatcher get() = dispatcher
        override val default: CoroutineDispatcher get() = dispatcher
    }
}
