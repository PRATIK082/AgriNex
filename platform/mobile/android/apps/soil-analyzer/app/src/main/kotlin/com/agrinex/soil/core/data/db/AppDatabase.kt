package com.agrinex.soil.core.data.db

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.TypeConverters
import androidx.room.migration.Migration

/**
 * Migration policy:
 *  - Schema JSON is exported to app/schemas and committed for review.
 *  - Every version bump ships an explicit Migration. Destructive fallback is
 *    deliberately not registered: losing provenance is worse than failing.
 *  - New columns are nullable or have SQL defaults; published meanings never
 *    change.
 */
object DatabaseMigrations {
    val MIGRATION_1_2 = object : Migration(1, 2) {
        override fun migrate(db: androidx.sqlite.db.SupportSQLiteDatabase) {
            db.execSQL(
                "ALTER TABLE scans ADD COLUMN illumination TEXT NOT NULL DEFAULT 'white'",
            )
        }
    }

    val ALL: Array<Migration> = arrayOf(MIGRATION_1_2)
}

@Database(
    entities = [
        DeviceEntity::class,
        SampleEntity::class,
        ScanEntity::class,
        ChannelEntity::class,
        ParameterRecordEntity::class,
        LabResultEntity::class,
    ],
    version = 2,
    exportSchema = true,
)
@TypeConverters(Converters::class)
abstract class AppDatabase : RoomDatabase() {
    abstract fun deviceDao(): DeviceDao
    abstract fun sampleDao(): SampleDao
    abstract fun scanDao(): ScanDao
    abstract fun parameterRecordDao(): ParameterRecordDao
    abstract fun labResultDao(): LabResultDao

    companion object {
        fun create(context: Context): AppDatabase =
            Room.databaseBuilder(
                context.applicationContext,
                AppDatabase::class.java,
                "agrinex-soil.db",
            )
                .addMigrations(*DatabaseMigrations.ALL)
                .build()
    }
}
