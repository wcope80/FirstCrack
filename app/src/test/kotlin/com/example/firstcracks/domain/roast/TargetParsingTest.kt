package com.example.firstcracks.domain.roast

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class TargetParsingTest {

    @Test
    fun `parses minutes and seconds formats`() {
        assertEquals(600, parseTargetDurationSeconds("10:00"))
        assertEquals(615, parseTargetDurationSeconds("10:15"))
        assertEquals(605, parseTargetDurationSeconds("10:05"))
        assertEquals(65, parseTargetDurationSeconds("1:05"))
        assertEquals(59, parseTargetDurationSeconds("0:59"))
        assertEquals(600, parseTargetDurationSeconds(" 10:00 "))
    }

    @Test
    fun `parses plain minutes as whole minutes`() {
        assertEquals(600, parseTargetDurationSeconds("10"))
        assertEquals(0, parseTargetDurationSeconds("0"))
        assertEquals(540, parseTargetDurationSeconds("9"))
    }

    @Test
    fun `returns null for blank or invalid input`() {
        assertNull(parseTargetDurationSeconds(""))
        assertNull(parseTargetDurationSeconds("   "))
        assertNull(parseTargetDurationSeconds("abc"))
        assertNull(parseTargetDurationSeconds("10:"))
        assertNull(parseTargetDurationSeconds(":30"))
        assertNull(parseTargetDurationSeconds("10:60"))
        assertNull(parseTargetDurationSeconds("10:-1"))
        assertNull(parseTargetDurationSeconds("-1:30"))
        assertNull(parseTargetDurationSeconds("1:2:3"))
        assertNull(parseTargetDurationSeconds("-5"))
    }
}
