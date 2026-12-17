package com.frameboost.app.di

import android.content.Context
import androidx.room.Room
import com.frameboost.app.data.local.FrameBoostDatabase
import com.frameboost.app.data.local.dao.GameProfileDao
import com.frameboost.app.data.local.dao.SessionReportDao
import com.frameboost.app.data.repository.RoomGameProfileRepository
import com.frameboost.app.data.repository.RoomSessionReportRepository
import com.frameboost.app.domain.repository.GameProfileRepository
import com.frameboost.app.domain.repository.SessionReportRepository
import dagger.Binds
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

/**
 * Hilt bindings providing the Room database, DAOs, and Room-backed repositories.
 */
@Module
@InstallIn(SingletonComponent::class)
abstract class DatabaseModule {

    @Binds
    @Singleton
    abstract fun bindGameProfileRepository(
        repository: RoomGameProfileRepository,
    ): GameProfileRepository

    @Binds
    @Singleton
    abstract fun bindSessionReportRepository(
        repository: RoomSessionReportRepository,
    ): SessionReportRepository

    companion object {

        @Provides
        @Singleton
        fun provideFrameBoostDatabase(
            @ApplicationContext context: Context,
        ): FrameBoostDatabase = Room.databaseBuilder(
            context,
            FrameBoostDatabase::class.java,
            FrameBoostDatabase.DATABASE_NAME,
        )
            .addMigrations(FrameBoostDatabase.MIGRATION_1_2)
            .build()

        @Provides
        fun provideGameProfileDao(
            database: FrameBoostDatabase,
        ): GameProfileDao = database.gameProfileDao()

        @Provides
        fun provideSessionReportDao(
            database: FrameBoostDatabase,
        ): SessionReportDao = database.sessionReportDao()
    }
}
