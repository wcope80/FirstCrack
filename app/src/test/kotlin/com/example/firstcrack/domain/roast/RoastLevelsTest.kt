package com.example.firstcrack.domain.roast

import org.junit.Assert.assertEquals
import org.junit.Test

class RoastLevelsTest {

    @Test
    fun `scale matches Sweet Maria's roast card`() {
        assertEquals(
            listOf(
                "Cinnamon",
                "City",
                "City+",
                "Full City",
                "Full City+",
                "Vienna/Light French",
                "Full French",
                "Italian"
            ),
            RoastLevels.ALL
        )
    }

    @Test
    fun `current labels are case insensitive and preserved`() {
        assertEquals("City+", RoastLevels.normalize("city+"))
        assertEquals("Vienna/Light French", RoastLevels.normalize("vienna/light french"))
        assertEquals("Full French", RoastLevels.normalize("FULL FRENCH"))
        assertEquals("Italian", RoastLevels.normalize("italian"))
    }

    @Test
    fun `unknown values are kept for display and fall back to default for slider`() {
        assertEquals("Custom Roast", RoastLevels.display("Custom Roast"))
        assertEquals(RoastLevels.ALL.indexOf(RoastLevels.DEFAULT), RoastLevels.indexOf("Custom Roast"))
    }

    @Test
    fun `blank values use the default roast level`() {
        assertEquals(RoastLevels.DEFAULT, RoastLevels.normalize(""))
        assertEquals(RoastLevels.DEFAULT, RoastLevels.normalize("   "))
    }
}
