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
    fun migrate1To5_preservesSessionAndAddsTargetColumns() {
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
            5,
            true,
            RoastDatabase.MIGRATION_1_2,
            RoastDatabase.MIGRATION_2_3,
            RoastDatabase.MIGRATION_3_4,
            RoastDatabase.MIGRATION_4_5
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
        db.query("SELECT COUNT(*) FROM temperature_readings WHERE roastSessionId = 1").use { cursor ->
            assertTrue(cursor.moveToFirst())
            assertEquals(1, cursor.getInt(0))
        }
        db.close()
    }
}
