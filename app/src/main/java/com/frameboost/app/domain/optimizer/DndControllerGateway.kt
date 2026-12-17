package com.frameboost.app.domain.optimizer

/**
 * Gateway for checking Do Not Disturb policy access and reading, enabling, or
 * restoring Android's notification interruption filter.
 */
interface DndControllerGateway {

    /**
     * Returns `true` when notification policy access is granted to FrameBoost.
     */
    fun hasPolicyAccess(): Boolean

    /**
     * Captures the active Android interruption filter constant, or `null` if unavailable.
     */
    suspend fun getCurrentInterruptionFilter(): Int?

    /**
     * Enables gaming Do Not Disturb mode, returning `true` if successfully applied.
     */
    suspend fun enableGamingDnd(): Boolean

    /**
     * Restores the previously captured interruption [filter], returning `true` if restored.
     */
    suspend fun restoreInterruptionFilter(filter: Int): Boolean
}
