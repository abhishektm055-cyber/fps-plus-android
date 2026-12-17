package com.frameboost.app.domain.optimizer

/**
 * Gateway responsible for launching the target game package via Android's package manager.
 */
interface GameLauncherGateway {

    /**
     * Attempts to launch the main launcher activity for [packageName].
     *
     * @return `true` if a launch intent was resolved and started cleanly, `false` otherwise.
     */
    suspend fun launchGame(packageName: String): Boolean
}
