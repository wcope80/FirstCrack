package com.example.firstcracks.data

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class AppPreferencesTest {

    private lateinit var context: Context

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        context.getSharedPreferences("app_settings", Context.MODE_PRIVATE).edit().clear().commit()
    }

    @Test
    fun `defaults are applied`() {
        val prefs = AppPreferences(context)
        assertFalse(prefs.countdownBeepsEnabled.value)
        assertEquals(TemperatureUnit.FAHRENHEIT, prefs.temperatureUnit.value)
        assertEquals(AppPreferences.DEFAULT_PLAN_TOLERANCE_PERCENT, prefs.planTolerancePercent.value, 0.001f)
    }

    @Test
    fun `values persist and publish updates`() {
        val prefs = AppPreferences(context)

        prefs.setCountdownBeepsEnabled(true)
        prefs.setTemperatureUnit(TemperatureUnit.CELSIUS)
        prefs.setPlanTolerancePercent(10f)

        assertTrue(prefs.countdownBeepsEnabled.value)
        assertEquals(TemperatureUnit.CELSIUS, prefs.temperatureUnit.value)
        assertEquals(10f, prefs.planTolerancePercent.value, 0.001f)

        val reloaded = AppPreferences(context)
        assertTrue(reloaded.countdownBeepsEnabled.value)
        assertEquals(TemperatureUnit.CELSIUS, reloaded.temperatureUnit.value)
        assertEquals(10f, reloaded.planTolerancePercent.value, 0.001f)
    }

    @Test
    fun `plan tolerance is clamped to supported range`() {
        val prefs = AppPreferences(context)

        prefs.setPlanTolerancePercent(1f)
        assertEquals(AppPreferences.MIN_PLAN_TOLERANCE_PERCENT, prefs.planTolerancePercent.value, 0.001f)

        prefs.setPlanTolerancePercent(50f)
        assertEquals(AppPreferences.MAX_PLAN_TOLERANCE_PERCENT, prefs.planTolerancePercent.value, 0.001f)
    }
}
