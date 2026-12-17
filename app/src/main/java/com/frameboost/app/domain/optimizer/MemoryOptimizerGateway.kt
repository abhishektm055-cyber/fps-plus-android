package com.frameboost.app.domain.optimizer

/**
 * Gateway for querying live RAM availability and performing best-effort
 * background process trimming via standard Android APIs.
 */
interface MemoryOptimizerGateway {

    /**
     * Returns currently available system memory in megabytes.
     */
    suspend fun getAvailableRamMb(): Int

    /**
     * Returns total device memory in megabytes.
     */
    suspend fun getTotalRamMb(): Int

    /**
     * Requests background process cleanup for eligible packages while excluding
     * [excludePackages] (such as the target game and FrameBoost itself).
     *
     * @return Count of background packages targeted/trimmed.
     */
    suspend fun killEligibleBackgroundProcesses(excludePackages: Set<String>): Int
}
