package com.example.firstcrack.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

@Database(
    entities = [RoastSessionEntity::class, TemperatureReadingEntity::class],
    version = 8,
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
                val legacyFcTempExpr = if (hasLegacyFcTemp) "COALESCE(firstCrackTempF, 0.0)" else "0.0"

                data class LegacyFirstCrack(
                    val sessionId: Long,
                    val seconds: Int,
                    val tempF: Double
                )

                val legacyFirstCrackReadings = mutableListOf<LegacyFirstCrack>()
                db.query(
                    "SELECT id, firstCrackSeconds, $legacyFcTempExpr " +
                        "FROM roast_sessions WHERE firstCrackSeconds IS NOT NULL"
                ).use { cursor ->
                    while (cursor.moveToNext()) {
                        legacyFirstCrackReadings += LegacyFirstCrack(
                            sessionId = cursor.getLong(0),
                            seconds = cursor.getInt(1),
                            tempF = cursor.getDouble(2)
                        )
                    }
                }

                for (legacy in legacyFirstCrackReadings) {
                    // Mark the reading closest to the legacy session first-crack time.
                    val readingId = db.query(
                        "SELECT id FROM temperature_readings WHERE roastSessionId = ? " +
                            "ORDER BY ABS(timestampSeconds - ?), id LIMIT 1",
                        arrayOf<Any>(legacy.sessionId, legacy.seconds)
                    ).use { cursor ->
                        if (cursor.moveToFirst()) cursor.getLong(0) else null
                    }
                    if (readingId != null) {
                        db.execSQL(
                            "UPDATE temperature_readings SET isFirstCrack = 1 WHERE id = ?",
                            arrayOf(readingId)
                        )
                    } else {
                        // If no reading could be marked (e.g. no readings), insert one.
                        db.execSQL(
                            "INSERT INTO temperature_readings " +
                                "(roastSessionId, timestampSeconds, temperatureF, isFirstCrack) " +
                                "VALUES (?, ?, ?, 1)",
                            arrayOf<Any>(legacy.sessionId, legacy.seconds, legacy.tempF)
                        )
                    }
                }
            }
        }

        internal val MIGRATION_6_7 = object : Migration(6, 7) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "ALTER TABLE roast_sessions ADD COLUMN targetCurveExponent REAL NOT NULL DEFAULT 1.85"
                )
            }
        }

        /**
         * Rewrite roast levels saved with the old scale so runtime code no longer needs
         * legacy aliases. The mapping is intentionally frozen here; migrations must not
         * follow future changes to the display scale.
         */
        internal val MIGRATION_7_8 = object : Migration(7, 8) {
            override fun migrate(db: SupportSQLiteDatabase) {
                val legacyMap = mapOf(
                    "light" to "Cinnamon",
                    "light-medium" to "City",
                    "light medium" to "City",
                    "medium" to "City+",
                    "medium-dark" to "Full City",
                    "medium dark" to "Full City",
                    "dark" to "Full City+",
                    "vienna" to "Vienna/Light French",
                    "light french" to "Vienna/Light French",
                    "french" to "Full French",
                    "italian" to "Italian"
                )
                for ((legacy, current) in legacyMap) {
                    db.execSQL(
                        "UPDATE roast_sessions SET roastLevel = ? " +
                            "WHERE LOWER(TRIM(roastLevel)) = ?",
                        arrayOf<Any>(current, legacy)
                    )
                }
            }
        }

        fun getInstance(context: Context): RoastDatabase {
            return INSTANCE ?: synchronized(this) {
                val instance = Room.databaseBuilder(
                    context.applicationContext,
                    RoastDatabase::class.java,
                    "first_crack_db"
                )
                    .addMigrations(
                        MIGRATION_1_2,
                        MIGRATION_2_3,
                        MIGRATION_3_4,
                        MIGRATION_4_5,
                        MIGRATION_5_6,
                        MIGRATION_6_7,
                        MIGRATION_7_8
                    )
                    .build()
                INSTANCE = instance
                instance
            }
        }
    }
}
