package com.frameboost.app.domain.optimizer

import com.frameboost.app.domain.model.StorageHealth

/**
 * Gateway for inspecting internal storage health and safely clearing only
 * FrameBoost's own application cache directories.
 */
interface StorageInspectorGateway {

    /**
     * Deletes FrameBoost's own cached files and returns the measured kilobytes freed.
     */
    suspend fun clearOwnCache(): Long

    /**
     * Reads current internal storage capacity and computes [StorageHealth].
     */
    suspend fun getStorageHealth(): StorageHealth
}
