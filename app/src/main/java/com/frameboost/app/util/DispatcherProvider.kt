package com.frameboost.app.util

import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers

/**
 * Abstraction over [CoroutineDispatcher] instances so coroutines can be
 * injected and overridden deterministically in unit tests.
 */
interface DispatcherProvider {
    val main: CoroutineDispatcher
    val io: CoroutineDispatcher
    val default: CoroutineDispatcher
}

/**
 * Default [DispatcherProvider] backed by standard Kotlin [Dispatchers].
 *
 * Uses property getters rather than eager field capture so construction stays
 * lightweight and test overrides such as `Dispatchers.setMain` are respected.
 */
class DefaultDispatcherProvider : DispatcherProvider {
    override val main: CoroutineDispatcher
        get() = Dispatchers.Main

    override val io: CoroutineDispatcher
        get() = Dispatchers.IO

    override val default: CoroutineDispatcher
        get() = Dispatchers.Default
}
