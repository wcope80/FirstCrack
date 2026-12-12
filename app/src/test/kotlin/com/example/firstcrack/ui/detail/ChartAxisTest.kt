package com.example.firstcrack.ui.detail

import org.junit.Assert.assertEquals
import org.junit.Test

class ChartAxisTest {

    @Test
    fun `fractional tick spacing keeps decimal labels`() {
        val decimals = axisLabelDecimals(2.5f)
        assertEquals(1, decimals)
        assertEquals("0", formatAxisMinutes(0f, decimals))
        assertEquals("2.5", formatAxisMinutes(2.5f, decimals))
        assertEquals("5", formatAxisMinutes(5f, decimals))
        assertEquals("7.5", formatAxisMinutes(7.5f, decimals))
        assertEquals("10", formatAxisMinutes(10f, decimals))
    }

    @Test
    fun `labels no longer round 1_5 and 4_5`() {
        val decimals = axisLabelDecimals(1.5f)
        assertEquals("1.5", formatAxisMinutes(1.5f, decimals))
        assertEquals("4.5", formatAxisMinutes(4.5f, decimals))
    }

    @Test
    fun `whole tick spacing uses integers`() {
        val decimals = axisLabelDecimals(2f)
        assertEquals(0, decimals)
        assertEquals("2", formatAxisMinutes(2f, decimals))
        assertEquals("10", formatAxisMinutes(10f, decimals))
    }

    @Test
    fun `small tick spacing keeps two decimals`() {
        val decimals = axisLabelDecimals(0.05f)
        assertEquals(2, decimals)
        assertEquals("0.05", formatAxisMinutes(0.05f, decimals))
    }
}
