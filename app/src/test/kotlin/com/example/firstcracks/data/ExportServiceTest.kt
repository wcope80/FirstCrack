package com.example.firstcracks.data

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.example.firstcracks.data.local.RoastSessionEntity
import com.example.firstcracks.data.local.RoastWithReadings
import com.example.firstcracks.data.local.TemperatureReadingEntity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28])
class ExportServiceTest {

    private lateinit var context: Context

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
    }

    @Test
    fun `export writes json with session targets and readings`() {
        val service = ExportService(context)
        val roast = RoastWithReadings(
            session = RoastSessionEntity(
                id = 1,
                beanName = "Kenya AA",
                roastDate = 1_700_000_000_000L,
                durationSeconds = 620,
                roastLevel = "Light",
                notes = "Bright",
                preBatchWeightG = 250.0,
                postBatchWeightG = 212.5,
                targetDropTempF = 428.0,
                targetDurationSeconds = 600,
                targetCurveExponent = 2.05
            ),
            readings = listOf(
                TemperatureReadingEntity(id = 1, roastSessionId = 1, timestampSeconds = 90, temperatureF = 200.0),
                TemperatureReadingEntity(id = 2, roastSessionId = 1, timestampSeconds = 620, temperatureF = 428.0)
            )
        )

        val result = service.exportToJson(roast)

        assertTrue(result.isSuccess)
        val path = result.getOrNull()
        assertNotNull(path)
        val file = File(path!!)
        assertTrue(file.exists())
        val content = file.readText()

        assertTrue(content.contains("\"beanName\": \"Kenya AA\""))
        assertTrue(content.contains("\"durationSeconds\": 620"))
        assertTrue(content.contains("\"roastLevel\": \"Cinnamon\""))
        assertTrue(content.contains("\"notes\": \"Bright\""))
        assertTrue(content.contains("\"preBatchWeightG\": 250.0"))
        assertTrue(content.contains("\"postBatchWeightG\": 212.5"))
        assertTrue(content.contains("\"targetDropTempF\": 428.0"))
        assertTrue(content.contains("\"targetDurationSeconds\": 600"))
        assertTrue(content.contains("\"targetCurveExponent\": 2.05"))
        assertTrue(content.contains("\"timestampSeconds\": 90"))
        assertTrue(content.contains("\"temperatureF\": 200.0"))

        assertTrue(path.endsWith(".json"))
        assertEquals("FirstCrack", file.parentFile?.name)
    }
}
