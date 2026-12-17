package com.frameboost.app.di

import android.content.Context
import android.content.SharedPreferences
import androidx.datastore.core.DataStore
import androidx.datastore.core.handlers.ReplaceFileCorruptionHandler
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.preferencesDataStoreFile
import com.frameboost.app.data.local.preferences.ReversibleStateStorage
import com.frameboost.app.data.local.preferences.SharedPreferencesReversibleStateStorage
import com.frameboost.app.data.repository.DataStoreSettingsRepository
import com.frameboost.app.data.repository.LocalReversibleStateRepository
import com.frameboost.app.domain.repository.ReversibleStateRepository
import com.frameboost.app.domain.repository.SettingsRepository
import com.frameboost.app.util.DispatcherProvider
import dagger.Binds
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import javax.inject.Named
import javax.inject.Singleton

/**
 * Hilt DI bindings for Preferences [DataStore], crash-safe reversible state
 * storage, and their domain repositories.
 */
@Module
@InstallIn(SingletonComponent::class)
abstract class PreferencesModule {

    @Binds
    @Singleton
    abstract fun bindReversibleStateStorage(
        impl: SharedPreferencesReversibleStateStorage,
    ): ReversibleStateStorage

    @Binds
    @Singleton
    abstract fun bindSettingsRepository(
        impl: DataStoreSettingsRepository,
    ): SettingsRepository

    @Binds
    @Singleton
    abstract fun bindReversibleStateRepository(
        impl: LocalReversibleStateRepository,
    ): ReversibleStateRepository

    companion object {
        private const val SETTINGS_DATASTORE_NAME = "frameboost_settings"

        /**
         * Provides the singleton Preferences [DataStore] for global application settings.
         */
        @Provides
        @Singleton
        fun providePreferencesDataStore(
            @ApplicationContext context: Context,
            dispatcherProvider: DispatcherProvider,
        ): DataStore<Preferences> = PreferenceDataStoreFactory.create(
            corruptionHandler = ReplaceFileCorruptionHandler { emptyPreferences() },
            scope = CoroutineScope(dispatcherProvider.io + SupervisorJob()),
            produceFile = { context.preferencesDataStoreFile(SETTINGS_DATASTORE_NAME) },
        )

        /**
         * Provides the dedicated [SharedPreferences] file used for synchronous
         * pre-tweak reversible system state snapshots.
         */
        @Provides
        @Singleton
        @Named(SharedPreferencesReversibleStateStorage.PREFS_NAME)
        fun provideReversibleStateSharedPreferences(
            @ApplicationContext context: Context,
        ): SharedPreferences = context.getSharedPreferences(
            SharedPreferencesReversibleStateStorage.PREFS_NAME,
            Context.MODE_PRIVATE,
        )
    }
}
