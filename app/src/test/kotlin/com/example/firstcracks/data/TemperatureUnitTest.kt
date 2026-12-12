package com.example.firstcracks.data

import org.junit.Assert.assertEquals
import org.junit.Test

class TemperatureUnitTest {

    private val delta = 1e-6

    @Test
    fun `fahrenheit conversions are identity`() {
        val unit = TemperatureUnit.FAHRENHEIT
        assertEquals(350.0, unit.toFahrenheit(350.0), delta)
        assertEquals(350.0, unit.fromFahrenheit(350.0), delta)
    }

    @Test
    fun `celsius converts to and from fahrenheit`() {
        val unit = TemperatureUnit.CELSIUS
        assertEquals(32.0, unit.toFahrenheit(0.0), delta)
        assertEquals(212.0, unit.toFahrenheit(100.0), delta)
        assertEquals(0.0, unit.fromFahrenheit(32.0), delta)
        assertEquals(100.0, unit.fromFahrenheit(212.0), delta)
        assertEquals(176.666666, unit.fromFahrenheit(350.0), 1e-4)
    }

    @Test
    fun `format and formatInput use unit symbol and value`() {
        assertEquals("350.0°F", TemperatureUnit.FAHRENHEIT.format(350.0))
        assertEquals("176.7°C", TemperatureUnit.CELSIUS.format(350.0))
        assertEquals("200.0°F", TemperatureUnit.FAHRENHEIT.formatInput("200"))
        assertEquals("200.0°C", TemperatureUnit.CELSIUS.formatInput("200"))
        assertEquals("—", TemperatureUnit.FAHRENHEIT.formatInput("abc"))
    }
}
