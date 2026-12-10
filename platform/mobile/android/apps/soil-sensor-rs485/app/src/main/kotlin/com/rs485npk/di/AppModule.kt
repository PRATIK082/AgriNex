package com.rs485npk.di

import android.content.Context
import androidx.room.Room
import com.rs485npk.data.local.AppDatabase
import com.rs485npk.data.local.PreferencesManager
import com.rs485npk.data.local.dao.SensorProfileDao
import com.rs485npk.data.local.dao.SensorReadingDao
import com.rs485npk.data.remote.ModbusManager
import com.rs485npk.data.repository.NPKRepositoryImpl
import com.rs485npk.domain.repository.NPKRepository
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
object AppModule {

    @Provides
    @Singleton
    fun provideAppDatabase(@ApplicationContext context: Context): AppDatabase {
        return Room.databaseBuilder(
            context,
            AppDatabase::class.java,
            AppDatabase.DATABASE_NAME
        ).build()
    }

    @Provides
    @Singleton
    fun provideSensorProfileDao(database: AppDatabase): SensorProfileDao {
        return database.sensorProfileDao()
    }

    @Provides
    @Singleton
    fun provideSensorReadingDao(database: AppDatabase): SensorReadingDao {
        return database.sensorReadingDao()
    }

    @Provides
    @Singleton
    fun providePreferencesManager(@ApplicationContext context: Context): PreferencesManager {
        return PreferencesManager(context)
    }

    @Provides
    @Singleton
    fun provideModbusManager(@ApplicationContext context: Context): ModbusManager {
        return ModbusManager(context)
    }

    @Provides
    @Singleton
    fun provideNPKRepository(
        profileDao: SensorProfileDao,
        readingDao: SensorReadingDao,
        preferencesManager: PreferencesManager
    ): NPKRepository {
        return NPKRepositoryImpl(profileDao, readingDao, preferencesManager)
    }
}
