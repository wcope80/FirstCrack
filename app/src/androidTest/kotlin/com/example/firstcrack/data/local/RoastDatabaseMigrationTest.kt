package com.example.firstcrack.data.local

import android.content.Context
import androidx.room.Room
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.sqlite.db.SupportSQLiteOpenHelper
import androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class RoastDatabaseMigrationTest {

    private val testDb = "migration-test"
    private lateinit var context: Context

    @Before
    fun setUp() {
        context = InstrumentationRegistry.getInstrumentation().targetContext
        context.deleteDatabase(testDb)
    }

    @After
    fun tearDown() {
        context.deleteDatabase(testDb)
    }

    @Test
    fun migrate1To8_preservesSessionAndAddsColumns() {
        createOldDatabase(
            version = 1,
            schema = listOf(V1_SESSION_TABLE, V1_READING_TABLE, READING_INDEX)
        ) { db ->
            db.execSQL(
                """
                INSERT INTO roast_sessions (id, beanName, roastDate, durationSeconds, roastLevel, notes)
                VALUES (1, 'Legacy Bean', 1000, 600, 'Medium', 'note')
                """.trimIndent()
            )
            db.execSQL(
                """
                INSERT INTO temperature_readings (id, roastSessionId, timestampSeconds, temperatureF)
                VALUES (1, 1, 90, 200.0)
                """.trimIndent()
            )
        }

        val db = openMigratedDatabase()
        db.openHelper.writableDatabase.query(
            "SELECT beanName, firstCrackSeconds, chargeTempF, preBatchWeightG, " +
                "targetDropTempF, targetDurationSeconds, targetCurveExponent, roastLevel " +
                "FROM roast_sessions WHERE id = 1"
        ).use { cursor ->
            assertTrue(cursor.moveToFirst())
            assertEquals("Legacy Bean", cursor.getString(0))
            assertTrue(cursor.isNull(1))
            assertTrue(cursor.isNull(2))
            assertTrue(cursor.isNull(3))
            assertTrue(cursor.isNull(4))
            assertTrue(cursor.isNull(5))
            assertEquals(1.85, cursor.getDouble(6), 0.0001)
            assertEquals("City+", cursor.getString(7))
        }
        db.openHelper.writableDatabase.query(
            "SELECT isFirstCrack FROM temperature_readings WHERE id = 1"
        ).use { cursor ->
            assertTrue(cursor.moveToFirst())
            assertEquals(0, cursor.getInt(0))
        }
        db.close()
    }

    @Test
    fun migrate5To6_backfillsLegacyFirstCrack() {
        createOldDatabase(
            version = 5,
            schema = listOf(V5_SESSION_TABLE, V5_READING_TABLE, READING_INDEX)
        ) { db ->
            db.execSQL(
                """
                INSERT INTO roast_sessions (id, beanName, roastDate, durationSeconds, roastLevel, notes, firstCrackSeconds, firstCrackTempF)
                VALUES (1, 'Match', 1000, 600, 'Medium', '', 300, 390.0)
                """.trimIndent()
            )
            db.execSQL(
                """
                INSERT INTO temperature_readings (id, roastSessionId, timestampSeconds, temperatureF)
                VALUES (1, 1, 90, 200.0), (2, 1, 305, 392.0), (3, 1, 600, 430.0)
                """.trimIndent()
            )
            db.execSQL(
                """
                INSERT INTO roast_sessions (id, beanName, roastDate, durationSeconds, roastLevel, notes, firstCrackSeconds, firstCrackTempF)
                VALUES (2, 'NoReadings', 1000, 600, 'Medium', '', 280, 385.0)
                """.trimIndent()
            )
        }

        val db = openMigratedDatabase()
        db.openHelper.writableDatabase.query(
            "SELECT id, isFirstCrack FROM temperature_readings " +
                "WHERE roastSessionId = 1 ORDER BY timestampSeconds"
        ).use { cursor ->
            assertTrue(cursor.moveToFirst())
            assertEquals(0, cursor.getInt(1))
            assertTrue(cursor.moveToNext())
            assertEquals(1, cursor.getInt(1))
            assertTrue(cursor.moveToNext())
            assertEquals(0, cursor.getInt(1))
        }
        db.openHelper.writableDatabase.query(
            "SELECT timestampSeconds, temperatureF, isFirstCrack FROM temperature_readings " +
                "WHERE roastSessionId = 2"
        ).use { cursor ->
            assertTrue(cursor.moveToFirst())
            assertEquals(280, cursor.getInt(0))
            assertEquals(385.0, cursor.getDouble(1), 0.001)
            assertEquals(1, cursor.getInt(2))
        }
        db.close()
    }

    @Test
    fun migrate6To7_addsDefaultCurveExponent() {
        createOldDatabase(
            version = 6,
            schema = listOf(V6_SESSION_TABLE, V6_READING_TABLE, READING_INDEX)
        ) { db ->
            db.execSQL(
                """
                INSERT INTO roast_sessions (
                    id, beanName, roastDate, durationSeconds, roastLevel, notes,
                    targetDropTempF, targetDurationSeconds
                ) VALUES (1, 'Legacy Target Bean', 1000, 600, 'Medium', '', 430.0, 600)
                """.trimIndent()
            )
        }

        val db = openMigratedDatabase()
        db.openHelper.writableDatabase.query(
            "SELECT beanName, targetDropTempF, targetDurationSeconds, targetCurveExponent " +
                "FROM roast_sessions WHERE id = 1"
        ).use { cursor ->
            assertTrue(cursor.moveToFirst())
            assertEquals("Legacy Target Bean", cursor.getString(0))
            assertEquals(430.0, cursor.getDouble(1), 0.001)
            assertEquals(600, cursor.getInt(2))
            assertEquals(1.85, cursor.getDouble(3), 0.0001)
        }
        db.close()
    }

    @Test
    fun migrate7To8_normalizesLegacyRoastLevels() {
        createOldDatabase(
            version = 7,
            schema = listOf(V7_SESSION_TABLE, V6_READING_TABLE, READING_INDEX)
        ) { db ->
            val levels = listOf(
                "Light", "Light-Medium", "Medium", "Medium-Dark", "Dark",
                "Vienna", "French", "Italian", "Custom Roast"
            )
            levels.forEachIndexed { index, level ->
                db.execSQL(
                    """
                    INSERT INTO roast_sessions (
                        id, beanName, roastDate, durationSeconds, roastLevel, notes,
                        targetDropTempF, targetDurationSeconds, targetCurveExponent
                    ) VALUES (?, ?, 1000, 600, ?, '', 430.0, 600, 1.85)
                    """.trimIndent(),
                    arrayOf<Any>(index + 1L, "Bean $index", level)
                )
            }
        }

        val db = openMigratedDatabase()
        val expected = listOf(
            "Cinnamon", "City", "City+", "Full City", "Full City+",
            "Vienna/Light French", "Full French", "Italian", "Custom Roast"
        )
        db.openHelper.writableDatabase.query(
            "SELECT roastLevel FROM roast_sessions ORDER BY id"
        ).use { cursor ->
            var index = 0
            while (cursor.moveToNext()) {
                assertEquals(expected[index], cursor.getString(0))
                index++
            }
            assertEquals(expected.size, index)
        }
        db.close()
    }

    private fun createOldDatabase(
        version: Int,
        schema: List<String>,
        insertData: (SupportSQLiteDatabase) -> Unit
    ) {
        val callback = object : SupportSQLiteOpenHelper.Callback(version) {
            override fun onCreate(db: SupportSQLiteDatabase) {
                schema.forEach(db::execSQL)
                insertData(db)
            }

            override fun onUpgrade(db: SupportSQLiteDatabase, oldVersion: Int, newVersion: Int) = Unit
        }
        val config = SupportSQLiteOpenHelper.Configuration.builder(context)
            .name(testDb)
            .callback(callback)
            .build()
        FrameworkSQLiteOpenHelperFactory().create(config).use { helper ->
            helper.writableDatabase
        }
    }

    private fun openMigratedDatabase(): RoastDatabase {
        val db = Room.databaseBuilder(context, RoastDatabase::class.java, testDb)
            .addMigrations(
                RoastDatabase.MIGRATION_1_2,
                RoastDatabase.MIGRATION_2_3,
                RoastDatabase.MIGRATION_3_4,
                RoastDatabase.MIGRATION_4_5,
                RoastDatabase.MIGRATION_5_6,
                RoastDatabase.MIGRATION_6_7,
                RoastDatabase.MIGRATION_7_8
            )
            .allowMainThreadQueries()
            .build()
        // Force Room to open and run migrations before assertions.
        db.openHelper.writableDatabase
        return db
    }

    private companion object {
        const val V1_SESSION_TABLE = """
            CREATE TABLE IF NOT EXISTS `roast_sessions` (
                `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                `beanName` TEXT NOT NULL,
                `roastDate` INTEGER NOT NULL,
                `durationSeconds` INTEGER NOT NULL,
                `roastLevel` TEXT NOT NULL,
                `notes` TEXT NOT NULL
            )
        """

        const val V1_READING_TABLE = """
            CREATE TABLE IF NOT EXISTS `temperature_readings` (
                `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                `roastSessionId` INTEGER NOT NULL,
                `timestampSeconds` INTEGER NOT NULL,
                `temperatureF` REAL NOT NULL,
                FOREIGN KEY(`roastSessionId`) REFERENCES `roast_sessions`(`id`)
                    ON UPDATE NO ACTION ON DELETE CASCADE
            )
        """

        const val V5_SESSION_TABLE = """
            CREATE TABLE IF NOT EXISTS `roast_sessions` (
                `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                `beanName` TEXT NOT NULL,
                `roastDate` INTEGER NOT NULL,
                `durationSeconds` INTEGER NOT NULL,
                `roastLevel` TEXT NOT NULL,
                `notes` TEXT NOT NULL,
                `firstCrackSeconds` INTEGER,
                `chargeTempF` REAL,
                `firstCrackTempF` REAL,
                `preBatchWeightG` REAL,
                `postBatchWeightG` REAL,
                `targetDropTempF` REAL,
                `targetDurationSeconds` INTEGER
            )
        """

        const val V5_READING_TABLE = """
            CREATE TABLE IF NOT EXISTS `temperature_readings` (
                `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                `roastSessionId` INTEGER NOT NULL,
                `timestampSeconds` INTEGER NOT NULL,
                `temperatureF` REAL NOT NULL,
                FOREIGN KEY(`roastSessionId`) REFERENCES `roast_sessions`(`id`)
                    ON UPDATE NO ACTION ON DELETE CASCADE
            )
        """

        const val V6_SESSION_TABLE = """
            CREATE TABLE IF NOT EXISTS `roast_sessions` (
                `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                `beanName` TEXT NOT NULL,
                `roastDate` INTEGER NOT NULL,
                `durationSeconds` INTEGER NOT NULL,
                `roastLevel` TEXT NOT NULL,
                `notes` TEXT NOT NULL,
                `firstCrackSeconds` INTEGER,
                `chargeTempF` REAL,
                `firstCrackTempF` REAL,
                `preBatchWeightG` REAL,
                `postBatchWeightG` REAL,
                `targetDropTempF` REAL,
                `targetDurationSeconds` INTEGER
            )
        """

        const val V6_READING_TABLE = """
            CREATE TABLE IF NOT EXISTS `temperature_readings` (
                `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                `roastSessionId` INTEGER NOT NULL,
                `timestampSeconds` INTEGER NOT NULL,
                `temperatureF` REAL NOT NULL,
                `isFirstCrack` INTEGER NOT NULL DEFAULT 0,
                FOREIGN KEY(`roastSessionId`) REFERENCES `roast_sessions`(`id`)
                    ON UPDATE NO ACTION ON DELETE CASCADE
            )
        """

        const val V7_SESSION_TABLE = """
            CREATE TABLE IF NOT EXISTS `roast_sessions` (
                `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                `beanName` TEXT NOT NULL,
                `roastDate` INTEGER NOT NULL,
                `durationSeconds` INTEGER NOT NULL,
                `roastLevel` TEXT NOT NULL,
                `notes` TEXT NOT NULL,
                `firstCrackSeconds` INTEGER,
                `chargeTempF` REAL,
                `firstCrackTempF` REAL,
                `preBatchWeightG` REAL,
                `postBatchWeightG` REAL,
                `targetDropTempF` REAL,
                `targetDurationSeconds` INTEGER,
                `targetCurveExponent` REAL NOT NULL DEFAULT 1.85
            )
        """

        const val READING_INDEX =
            "CREATE INDEX IF NOT EXISTS `index_temperature_readings_roastSessionId` " +
                "ON `temperature_readings` (`roastSessionId`)"
    }
}
