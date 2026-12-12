package com.example.firstcrack.data

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.firstcrack.data.local.RoastDatabase
import com.example.firstcrack.data.local.RoastSessionEntity
import com.example.firstcrack.data.local.TemperatureReadingEntity
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class RoastRepositoryTest {

    private lateinit var db: RoastDatabase
    private lateinit var repository: RoastRepository

    @Before
    fun setUp() {
        val context: Context = ApplicationProvider.getApplicationContext()
        db = Room.inMemoryDatabaseBuilder(context, RoastDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        repository = RoastRepository(db.roastDao())
    }

    @After
    fun tearDown() {
        db.close()
    }

    @Test
    fun `create session and readings are returned with relations`() = runTest {
        val sessionId = repository.createSession(
            RoastSessionEntity(
                beanName = "Ethiopia",
                roastDate = 1_000L,
                durationSeconds = 600,
                roastLevel = "Medium",
                notes = "Notes",
                targetDropTempF = 430.0,
                targetDurationSeconds = 600,
                targetCurveExponent = 2.1
            )
        )
        repository.addReadings(
            listOf(
                TemperatureReadingEntity(roastSessionId = sessionId, timestampSeconds = 90, temperatureF = 200.0),
                TemperatureReadingEntity(roastSessionId = sessionId, timestampSeconds = 300, temperatureF = 320.0),
                TemperatureReadingEntity(roastSessionId = sessionId, timestampSeconds = 600, temperatureF = 430.0)
            )
        )

        val all = repository.getAllSessions().first()
        assertEquals(1, all.size)
        assertEquals("Ethiopia", all.first().beanName)

        val withReadings = repository.getSessionWithReadingsOnce(sessionId)
        assertNotNull(withReadings)
        assertEquals(3, withReadings!!.readings.size)
        assertEquals(listOf(90, 300, 600), withReadings.readings.map { it.timestampSeconds })
        assertEquals(430.0, withReadings.session.targetDropTempF ?: 0.0, 0.001)
        assertEquals(2.1, withReadings.session.targetCurveExponent, 0.001)

        val readingsFlow = repository.getReadingsForSession(sessionId).first()
        assertEquals(3, readingsFlow.size)
    }

    @Test
    fun `create and update store canonical roast level casing`() = runTest {
        val sessionId = repository.createSession(
            RoastSessionEntity(
                beanName = "Casing",
                roastDate = 1_000L,
                durationSeconds = 600,
                roastLevel = "city+"
            )
        )
        val created = repository.getSessionWithReadingsOnce(sessionId)!!.session
        assertEquals("City+", created.roastLevel)

        repository.updateSession(created.copy(roastLevel = "FULL CITY", notes = "Edited"))

        val updated = repository.getSessionWithReadingsOnce(sessionId)!!.session
        assertEquals("Full City", updated.roastLevel)
        assertEquals("Edited", updated.notes)
    }

    @Test
    fun `sessions are ordered newest first and delete cascades readings`() = runTest {
        val olderId = repository.createSession(
            RoastSessionEntity(beanName = "Older", roastDate = 100L, durationSeconds = 500)
        )
        val newerId = repository.createSession(
            RoastSessionEntity(beanName = "Newer", roastDate = 200L, durationSeconds = 500)
        )
        repository.addReading(
            TemperatureReadingEntity(roastSessionId = olderId, timestampSeconds = 60, temperatureF = 210.0)
        )

        val ordered = repository.getAllSessions().first()
        assertEquals(listOf(newerId, olderId), ordered.map { it.id })

        val older = ordered.first { it.id == olderId }
        repository.deleteSession(older)

        val remaining = repository.getAllSessions().first()
        assertEquals(listOf(newerId), remaining.map { it.id })
        assertTrue(repository.getReadingsForSession(olderId).first().isEmpty())
    }
}
