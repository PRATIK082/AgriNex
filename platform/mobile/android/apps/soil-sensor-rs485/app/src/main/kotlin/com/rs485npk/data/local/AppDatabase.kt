package com.rs485npk.data.local

import androidx.room.Database
import androidx.room.RoomDatabase
import com.rs485npk.data.local.dao.SensorProfileDao
import com.rs485npk.data.local.dao.SensorReadingDao
import com.rs485npk.data.local.entity.SensorProfileEntity
import com.rs485npk.data.local.entity.SensorReadingEntity

@Database(
    entities = [
        SensorProfileEntity::class,
        SensorReadingEntity::class
    ],
    version = 1,
    exportSchema = false
)
abstract class AppDatabase : RoomDatabase() {
    abstract fun sensorProfileDao(): SensorProfileDao
    abstract fun sensorReadingDao(): SensorReadingDao

    companion object {
        const val DATABASE_NAME = "rs485npk_database"
    }
}
