package com.example.roastguide.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

@Database(
    entities = [RoastSessionEntity::class, TemperatureReadingEntity::class],
    version = 5,
    exportSchema = false
)
abstract class RoastDatabase : RoomDatabase() {
    abstract fun roastDao(): RoastDao

    companion object {
        @Volatile
        private var INSTANCE: RoastDatabase? = null

        internal val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE roast_sessions ADD COLUMN firstCrackSeconds INTEGER")
            }
        }

        internal val MIGRATION_2_3 = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE roast_sessions ADD COLUMN chargeTempF REAL")
                db.execSQL("ALTER TABLE roast_sessions ADD COLUMN firstCrackTempF REAL")
            }
        }

        internal val MIGRATION_3_4 = object : Migration(3, 4) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE roast_sessions ADD COLUMN preBatchWeightG REAL")
                db.execSQL("ALTER TABLE roast_sessions ADD COLUMN postBatchWeightG REAL")
            }
        }

        internal val MIGRATION_4_5 = object : Migration(4, 5) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE roast_sessions ADD COLUMN targetDropTempF REAL")
                db.execSQL("ALTER TABLE roast_sessions ADD COLUMN targetDurationSeconds INTEGER")
            }
        }

        fun getInstance(context: Context): RoastDatabase {
            return INSTANCE ?: synchronized(this) {
                val instance = Room.databaseBuilder(
                    context.applicationContext,
                    RoastDatabase::class.java,
                    "roast_guide_db"
                )
                    .addMigrations(MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4, MIGRATION_4_5)
                    .build()
                INSTANCE = instance
                instance
            }
        }
    }
}
