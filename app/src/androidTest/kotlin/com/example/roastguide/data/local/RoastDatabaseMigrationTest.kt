package com.example.roastguide.data.local

import androidx.room.testing.MigrationTestHelper
import androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.io.IOException

@RunWith(AndroidJUnit4::class)
class RoastDatabaseMigrationTest {

    private val testDb = "migration-test"

    @get:Rule
    val helper: MigrationTestHelper = MigrationTestHelper(
        InstrumentationRegistry.getInstrumentation(),
        RoastDatabase::class.java.canonicalName,
        FrameworkSQLiteOpenHelperFactory()
    )

    @Test
    @Throws(IOException::class)
    fun migrate1To6_preservesSessionAndAddsColumns() {
        var db = helper.createDatabase(testDb, 1)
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
        db.close()

        db = helper.runMigrationsAndValidate(
            testDb,
            6,
            true,
            RoastDatabase.MIGRATION_1_2,
            RoastDatabase.MIGRATION_2_3,
            RoastDatabase.MIGRATION_3_4,
            RoastDatabase.MIGRATION_4_5,
            RoastDatabase.MIGRATION_5_6
        )

        db.query("SELECT beanName, firstCrackSeconds, chargeTempF, preBatchWeightG, targetDropTempF, targetDurationSeconds FROM roast_sessions WHERE id = 1")
            .use { cursor ->
                assertTrue(cursor.moveToFirst())
                assertEquals("Legacy Bean", cursor.getString(0))
                assertTrue(cursor.isNull(1))
                assertTrue(cursor.isNull(2))
                assertTrue(cursor.isNull(3))
                assertTrue(cursor.isNull(4))
                assertTrue(cursor.isNull(5))
            }
        db.query("SELECT isFirstCrack FROM temperature_readings WHERE id = 1").use { cursor ->
            assertTrue(cursor.moveToFirst())
            assertEquals(0, cursor.getInt(0))
        }
        db.close()
    }

    @Test
    @Throws(IOException::class)
    fun migrate5To6_backfillsLegacyFirstCrack() {
        var db = helper.createDatabase(testDb, 5)
        // Session with legacy FC matching a reading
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
        // Session with legacy FC but no readings
        db.execSQL(
            """
            INSERT INTO roast_sessions (id, beanName, roastDate, durationSeconds, roastLevel, notes, firstCrackSeconds, firstCrackTempF)
            VALUES (2, 'NoReadings', 1000, 600, 'Medium', '', 280, 385.0)
            """.trimIndent()
        )
        db.close()

        db = helper.runMigrationsAndValidate(
            testDb,
            6,
            true,
            RoastDatabase.MIGRATION_5_6
        )

        db.query("SELECT id, isFirstCrack FROM temperature_readings WHERE roastSessionId = 1 ORDER BY timestampSeconds")
            .use { cursor ->
                assertTrue(cursor.moveToFirst())
                assertEquals(0, cursor.getInt(1)) // 90s
                assertTrue(cursor.moveToNext())
                assertEquals(1, cursor.getInt(1)) // 305s closest to 300
                assertTrue(cursor.moveToNext())
                assertEquals(0, cursor.getInt(1)) // 600s
            }

        db.query("SELECT timestampSeconds, temperatureF, isFirstCrack FROM temperature_readings WHERE roastSessionId = 2")
            .use { cursor ->
                assertTrue(cursor.moveToFirst())
                assertEquals(280, cursor.getInt(0))
                assertEquals(385.0, cursor.getDouble(1), 0.001)
                assertEquals(1, cursor.getInt(2))
            }
        db.close()
    }
}
