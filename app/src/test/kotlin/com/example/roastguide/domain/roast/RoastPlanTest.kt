package com.example.roastguide.domain.roast

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

class RoastPlanTest {

    private val delta = 1e-6

    @Test
    fun `build returns null when targets missing or invalid`() {
        assertNull(RoastPlan.build(60, 200.0, null, 430.0))
        assertNull(RoastPlan.build(60, 200.0, 600, null))
        assertNull(RoastPlan.build(60, 200.0, 60, 430.0)) // targetTime <= anchor
        assertNull(RoastPlan.build(60, 200.0, 30, 430.0))
        assertNull(RoastPlan.build(60, 300.0, 600, 300.0)) // non-positive avg ROR
        assertNull(RoastPlan.build(60, 350.0, 600, 300.0))
    }

    @Test
    fun `build creates plan that hits target with declining ror`() {
        val plan = RoastPlan.build(
            anchorTimeSec = 90,
            anchorTempF = 200.0,
            targetTimeSec = 600,
            targetTempF = 430.0
        )
        assertNotNull(plan!!)
        assertEquals(200.0, plan.tempAt(90), 1e-4)
        assertEquals(430.0, plan.tempAt(600), 1e-4)

        val startRor = plan.rorAt(90)
        val midRor = plan.rorAt(345)
        val endRor = plan.rorAt(600)
        assertTrue("ROR should decline", startRor > midRor && midRor > endRor)
        assertTrue("End ROR should be positive", endRor > 0.0)
        assertEquals(startRor / 3.0, endRor, 1e-4)

        val avgRor = (430.0 - 200.0) / ((600 - 90) / 60.0)
        assertEquals(avgRor, (startRor + endRor) / 2.0, 1e-4)
    }

    @Test
    fun `tempAt and rorAt clamp to plan window`() {
        val plan = RoastPlan.build(100, 220.0, 700, 420.0)!!
        assertEquals(plan.tempAt(100), plan.tempAt(0), 1e-6)
        assertEquals(plan.tempAt(700), plan.tempAt(1000), 1e-6)
        assertEquals(plan.rorAt(100), plan.rorAt(50), 1e-6)
        assertEquals(plan.rorAt(700), plan.rorAt(900), 1e-6)
        assertTrue(plan.tempAt(400) > plan.tempAt(100))
        assertTrue(plan.tempAt(400) < plan.tempAt(700))
    }

    @Test
    fun `actualRorFPerMin computes interval rate`() {
        assertEquals(60.0, RoastPlan.actualRorFPerMin(60, 300.0, 120, 360.0)!!, delta)
        assertEquals(-30.0, RoastPlan.actualRorFPerMin(0, 350.0, 60, 320.0)!!, delta)
        assertNull(RoastPlan.actualRorFPerMin(60, 300.0, 60, 310.0))
        assertNull(RoastPlan.actualRorFPerMin(120, 300.0, 60, 310.0))
    }

    @Test
    fun `feedback reports delta and tolerance band`() {
        val plan = RoastPlan.build(60, 200.0, 660, 440.0)!!
        val onPlan = RoastPlan.feedback(plan, 360, plan.tempAt(360), 20.0, toleranceFraction = 0.075)
        assertEquals(0.0, onPlan.tempDeltaF, 1e-6)
        assertTrue(onPlan.withinTolerance)
        assertEquals(plan.rorAt(360), onPlan.planRorFPerMin, 1e-6)
        assertEquals(20.0, onPlan.actualRorFPerMin!!, delta)

        val rise = 240.0
        val above = RoastPlan.feedback(plan, 360, plan.tempAt(360) + rise * 0.10, null)
        assertTrue(above.tempDeltaF > 0)
        assertFalse(above.withinTolerance)
        assertNull(above.actualRorFPerMin)

        val below = RoastPlan.feedback(plan, 360, plan.tempAt(360) - rise * 0.10, 15.0)
        assertTrue(below.tempDeltaF < 0)
        assertFalse(below.withinTolerance)

        val edgeInside = RoastPlan.feedback(plan, 360, plan.tempAt(360) + rise * 0.05, 18.0, 0.075)
        assertTrue(edgeInside.withinTolerance)
        assertTrue(abs(edgeInside.tempDeltaF) <= rise * 0.075 + 1e-9)
    }
}
