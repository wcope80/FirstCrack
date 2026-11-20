package com.example.roastguide.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

@Database(
    entities = [RoastSessionEntity::class, TemperatureReadingEntity::class],
    version = 6,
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

        internal val MIGRATION_5_6 = object : Migration(5, 6) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "ALTER TABLE temperature_readings ADD COLUMN isFirstCrack INTEGER NOT NULL DEFAULT 0"
                )

                val sessionColumns = mutableSetOf<String>()
                db.query("PRAGMA table_info(roast_sessions)").use { cursor ->
                    val nameIndex = cursor.getColumnIndex("name")
                    while (cursor.moveToNext()) {
                        if (nameIndex >= 0) {
                            cursor.getString(nameIndex)?.let { sessionColumns.add(it.lowercase()) }
                        }
                    }
                }
                val hasLegacyFcSeconds = "firstcrackseconds" in sessionColumns
                if (!hasLegacyFcSeconds) return

                val hasLegacyFcTemp = "firstcracktempf" in sessionColumns
                val legacyFcTempExpr = if (hasLegacyFcTemp) "COALESCE(s.firstCrackTempF, 0.0)" else "0.0"

                // Mark the reading closest to the legacy session first-crack time.
                db.execSQL(
                    """
                    UPDATE temperature_readings
                    SET isFirstCrack = 1
                    WHERE id IN (
                        SELECT r.id
                        FROM temperature_readings r
                        INNER JOIN roast_sessions s ON r.roastSessionId = s.id
                        WHERE s.firstCrackSeconds IS NOT NULL
                          AND r.id = (
                              SELECT r2.id
                              FROM temperature_readings r2
                              WHERE r2.roastSessionId = s.id
                              ORDER BY ABS(r2.timestampSeconds - s.firstCrackSeconds), r2.id
                              LIMIT 1
                          )
                    )
                    """.trimIndent()
                )
                // If legacy FC exists but no reading could be marked (e.g. no readings), insert one.
                db.execSQL(
                    """
                    INSERT INTO temperature_readings (roastSessionId, timestampSeconds, temperatureF, isFirstCrack)
                    SELECT s.id, s.firstCrackSeconds, $legacyFcTempExpr, 1
                    FROM roast_sessions s
                    WHERE s.firstCrackSeconds IS NOT NULL
                      AND NOT EXISTS (
                          SELECT 1 FROM temperature_readings r
                          WHERE r.roastSessionId = s.id AND r.isFirstCrack = 1
                      )
                    """.trimIndent()
                )
            }
        }

        fun getInstance(context: Context): RoastDatabase {
            return INSTANCE ?: synchronized(this) {
                val instance = Room.databaseBuilder(
                    context.applicationContext,
                    RoastDatabase::class.java,
                    "roast_guide_db"
                )
                    .addMigrations(
                        MIGRATION_1_2,
                        MIGRATION_2_3,
                        MIGRATION_3_4,
                        MIGRATION_4_5,
                        MIGRATION_5_6
                    )
                    .build()
                INSTANCE = instance
                instance
            }
        }
    }
}
