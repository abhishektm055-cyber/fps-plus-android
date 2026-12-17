package com.frameboost.app.data.optimizer

import android.content.Context
import android.os.Environment
import android.os.StatFs
import com.frameboost.app.domain.model.StorageHealth
import com.frameboost.app.domain.optimizer.StorageInspectorGateway
import com.frameboost.app.util.DispatcherProvider
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.withContext
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Android implementation of [StorageInspectorGateway] that clears only FrameBoost's
 * own cache directories (preserving `cacheDir/exports/` for FileProvider CSV sharing)
 * and reads internal storage capacity via [StatFs].
 */
@Singleton
class AndroidStorageInspectorGateway @Inject constructor(
    @ApplicationContext private val context: Context,
    private val dispatchers: DispatcherProvider,
) : StorageInspectorGateway {

    override suspend fun clearOwnCache(): Long = withContext(dispatchers.io) {
        val bytesFreed = try {
            CacheCleanerHelper.clearCacheDirectoriesBytes(
                directories = listOf(context.cacheDir, context.externalCacheDir),
            )
        } catch (cancellation: CancellationException) {
            throw cancellation
        } catch (_: Exception) {
            0L
        }
        CacheCleanerHelper.bytesToKilobytes(bytesFreed)
    }

    override suspend fun getStorageHealth(): StorageHealth = withContext(dispatchers.io) {
        try {
            val dataDirectory = Environment.getDataDirectory()
            val statFs = StatFs(dataDirectory.path)
            StorageHealth.fromBytes(
                totalBytes = statFs.totalBytes,
                availableBytes = statFs.availableBytes,
            )
        } catch (cancellation: CancellationException) {
            throw cancellation
        } catch (_: Exception) {
            StorageHealth.fromBytes(totalBytes = 0L, availableBytes = 0L)
        }
    }
}
