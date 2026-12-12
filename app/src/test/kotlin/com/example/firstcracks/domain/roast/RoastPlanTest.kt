package com.example.firstcracks.domain.roast

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs
import kotlin.math.pow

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
    fun `buildProvisional uses half the charge as the turning point`() {
        val plan = RoastPlan.buildProvisional(
            chargeTempF = 330.0,
            targetTimeSec = 360,
            targetTempF = 400.0,
            curveExponent = 2.2
        )!!

        assertEquals(RoastPlan.DEFAULT_PROVISIONAL_TP_TIME_SEC, plan.anchorTimeSec)
        assertEquals(165.0, plan.anchorTempF, delta)
        assertEquals(360, plan.targetTimeSec)
        assertEquals(400.0, plan.targetTempF, delta)
        assertEquals(2.2, plan.curveExponent, delta)
    }

    @Test
    fun `buildProvisional rejects unusable charge and targets and clamps the exponent`() {
        assertNull(RoastPlan.buildProvisional(null, 360, 400.0))
        assertNull(RoastPlan.buildProvisional(0.0, 360, 400.0))
        assertNull(RoastPlan.buildProvisional(-330.0, 360, 400.0))
        assertNull(RoastPlan.buildProvisional(Double.NaN, 360, 400.0))
        assertNull(RoastPlan.buildProvisional(330.0, null, 400.0))
        assertNull(RoastPlan.buildProvisional(330.0, 360, null))
        assertNull(
            RoastPlan.buildProvisional(
                chargeTempF = 330.0,
                targetTimeSec = RoastPlan.DEFAULT_PROVISIONAL_TP_TIME_SEC,
                targetTempF = 400.0
            )
        )
        assertNull(
            RoastPlan.buildProvisional(
                chargeTempF = 800.0,
                targetTimeSec = 360,
                targetTempF = 400.0
            )
        )
        assertEquals(
            RoastPlan.MAX_CURVE_EXPONENT,
            RoastPlan.buildProvisional(330.0, 360, 400.0, curveExponent = 9.0)!!.curveExponent,
            delta
        )
    }

    @Test
    fun `provisionalTurningPointTempF estimates half the charge`() {
        assertEquals(165.0, RoastPlan.provisionalTurningPointTempF(330.0)!!, delta)
        assertNull(RoastPlan.provisionalTurningPointTempF(null))
        assertNull(RoastPlan.provisionalTurningPointTempF(0.0))
        assertNull(RoastPlan.provisionalTurningPointTempF(-1.0))
        assertNull(RoastPlan.provisionalTurningPointTempF(Double.POSITIVE_INFINITY))
    }

    @Test
    fun `build anchors the power curve exactly at turning point and target`() {
        val plan = RoastPlan.build(
            anchorTimeSec = 90,
            anchorTempF = 200.0,
            targetTimeSec = 630,
            targetTempF = 430.0
        )!!

        assertEquals(RoastPlan.DEFAULT_CURVE_EXPONENT, plan.curveExponent, delta)
        assertEquals(200.0, plan.tempAt(90), delta)
        assertEquals(430.0, plan.tempAt(630), delta)
        assertEquals(200.0, plan.tempAt(0), delta)
        assertEquals(430.0, plan.tempAt(900), delta)
    }

    @Test
    fun `default curve follows the requested power formula`() {
        val plan = RoastPlan.build(
            anchorTimeSec = 90,
            anchorTempF = 200.0,
            targetTimeSec = 630,
            targetTempF = 430.0
        )!!

        val quarterTime = 225 // u = 0.25
        val u = 0.25
        val expected = 200.0 + (430.0 - 200.0) * (1.0 - (1.0 - u).pow(1.85))
        assertEquals(expected, plan.tempAt(quarterTime), delta)
    }

    @Test
    fun `temperature increases monotonically and ror declines to zero`() {
        val plan = RoastPlan.build(
            anchorTimeSec = 90,
            anchorTempF = 200.0,
            targetTimeSec = 630,
            targetTempF = 430.0
        )!!

        var previousTemp = plan.tempAt(plan.anchorTimeSec)
        for (timeSec in plan.anchorTimeSec..plan.targetTimeSec step 5) {
            val currentTemp = plan.tempAt(timeSec)
            assertTrue("temperature should not decrease", currentTemp >= previousTemp - delta)
            previousTemp = currentTemp
        }

        val startRor = plan.rorAt(90)
        val quarterRor = plan.rorAt(225)
        val midRor = plan.rorAt(360)
        val lateRor = plan.rorAt(495)
        val endRor = plan.rorAt(630)
        assertTrue(startRor > quarterRor)
        assertTrue(quarterRor > midRor)
        assertTrue(midRor > lateRor)
        assertTrue(lateRor > endRor)
        assertEquals(0.0, endRor, delta)
        assertEquals(0.0, plan.rorAt(900), delta)
    }

    @Test
    fun `start ror reflects exponent and average planned rise`() {
        val plan = RoastPlan.build(
            anchorTimeSec = 90,
            anchorTempF = 200.0,
            targetTimeSec = 630,
            targetTempF = 430.0
        )!!

        val averageRor = (430.0 - 200.0) / ((630 - 90) / 60.0)
        assertEquals(averageRor, plan.averageRorFPerMin, delta)
        assertEquals(averageRor * RoastPlan.DEFAULT_CURVE_EXPONENT, plan.startRorFPerMin, delta)
        assertEquals(averageRor * 1.85, plan.rorAt(90), delta)
        assertEquals(0.0, plan.endRorFPerMin, delta)
    }

    @Test
    fun `higher exponent front loads the curve without moving anchors`() {
        val gentle = RoastPlan.build(90, 200.0, 630, 430.0, curveExponent = 1.5)!!
        val standard = RoastPlan.build(90, 200.0, 630, 430.0)!!
        val steep = RoastPlan.build(90, 200.0, 630, 430.0, curveExponent = 2.2)!!

        assertEquals(200.0, gentle.tempAt(90), delta)
        assertEquals(430.0, gentle.tempAt(630), delta)
        assertEquals(200.0, steep.tempAt(90), delta)
        assertEquals(430.0, steep.tempAt(630), delta)

        val midTime = 360
        assertTrue(gentle.tempAt(midTime) < standard.tempAt(midTime))
        assertTrue(standard.tempAt(midTime) < steep.tempAt(midTime))
        assertTrue(gentle.startRorFPerMin < standard.startRorFPerMin)
        assertTrue(standard.startRorFPerMin < steep.startRorFPerMin)
    }

    @Test
    fun `exponent is clamped to supported range`() {
        assertEquals(1.5, RoastPlan.sanitizeCurveExponent(0.5), delta)
        assertEquals(2.2, RoastPlan.sanitizeCurveExponent(5.0), delta)
        assertEquals(RoastPlan.DEFAULT_CURVE_EXPONENT, RoastPlan.sanitizeCurveExponent(Double.NaN), delta)
        assertEquals(
            RoastPlan.DEFAULT_CURVE_EXPONENT,
            RoastPlan.sanitizeCurveExponent(Double.POSITIVE_INFINITY),
            delta
        )

        val plan = RoastPlan.build(90, 200.0, 630, 430.0, curveExponent = 9.0)!!
        assertEquals(RoastPlan.MAX_CURVE_EXPONENT, plan.curveExponent, delta)
    }

    @Test
    fun `ror matches the local slope of the temperature curve`() {
        val plan = RoastPlan.build(90, 200.0, 630, 430.0)!!
        val timeSec = 360
        val slopePerSecond = (plan.tempAt(timeSec + 1) - plan.tempAt(timeSec - 1)) / 2.0
        assertEquals(plan.rorAt(timeSec), slopePerSecond * 60.0, 1e-2)
    }

    @Test
    fun `sample times include exact anchors and stay dense enough`() {
        val plan = RoastPlan.build(90, 200.0, 630, 430.0)!!
        val times = plan.sampleTimes(stepSec = 12)
        assertEquals(plan.anchorTimeSec, times.first())
        assertEquals(plan.targetTimeSec, times.last())
        assertEquals(46, times.size) // 45 twelve-second intervals
        for (i in 1 until times.size) {
            assertEquals(12, times[i] - times[i - 1])
        }

        val shortPlan = RoastPlan.build(100, 200.0, 200, 300.0)!!
        val shortTimes = shortPlan.sampleTimes(stepSec = 12)
        assertEquals(25, shortTimes.size) // minimum sample count
        assertEquals(shortPlan.anchorTimeSec, shortTimes.first())
        assertEquals(shortPlan.targetTimeSec, shortTimes.last())

        val longPlan = RoastPlan.build(0, 200.0, 3600, 430.0)!!
        val longTimes = longPlan.sampleTimes(stepSec = 12)
        assertEquals(241, longTimes.size) // maximum sample count
        assertEquals(longPlan.anchorTimeSec, longTimes.first())
        assertEquals(longPlan.targetTimeSec, longTimes.last())
    }

    @Test
    fun `actualRorFPerMin computes interval rate`() {
        assertEquals(60.0, RoastPlan.actualRorFPerMin(60, 300.0, 120, 360.0)!!, delta)
        assertEquals(-30.0, RoastPlan.actualRorFPerMin(0, 350.0, 60, 320.0)!!, delta)
        assertNull(RoastPlan.actualRorFPerMin(60, 300.0, 60, 310.0))
        assertNull(RoastPlan.actualRorFPerMin(120, 300.0, 60, 310.0))
    }

    @Test
    fun `feedback classifies the full status matrix`() {
        val plan = RoastPlan.build(60, 200.0, 660, 440.0)!!
        val time = 360
        val planTemp = plan.tempAt(time)
        val planRor = plan.rorAt(time)
        val rise = 240.0
        val below = planTemp - rise * 0.10
        val above = planTemp + rise * 0.10
        val rorHigh = planRor + 10.0
        val rorLow = planRor - 10.0
        val rorNear = planRor + 0.5

        fun status(temp: Double, ror: Double?) =
            RoastPlan.feedback(plan, time, temp, ror).status

        assertEquals(RoastPlan.PlanStatus.INSUFFICIENT_DATA, status(planTemp, null))
        assertEquals(RoastPlan.PlanStatus.ON_PLAN, status(planTemp, planRor))
        assertEquals(RoastPlan.PlanStatus.ROR_HIGH, status(planTemp, rorHigh))
        assertEquals(RoastPlan.PlanStatus.ROR_LOW, status(planTemp, rorLow))
        assertEquals(RoastPlan.PlanStatus.CATCHING_UP, status(below, rorHigh))
        assertEquals(RoastPlan.PlanStatus.FALLING_BEHIND, status(below, rorLow))
        assertEquals(RoastPlan.PlanStatus.HOLDING_BELOW, status(below, rorNear))
        assertEquals(RoastPlan.PlanStatus.COOLING_BACK, status(above, rorLow))
        assertEquals(RoastPlan.PlanStatus.RUNNING_HOT, status(above, rorHigh))
        assertEquals(RoastPlan.PlanStatus.HOLDING_ABOVE, status(above, rorNear))
    }

    @Test
    fun `feedback reports deltas and tolerance flags`() {
        val plan = RoastPlan.build(60, 200.0, 660, 440.0)!!
        val time = 360
        val planTemp = plan.tempAt(time)
        val planRor = plan.rorAt(time)
        val rise = 240.0

        val onPlan = RoastPlan.feedback(plan, time, planTemp, planRor, toleranceFraction = 0.075)
        assertEquals(0.0, onPlan.tempDeltaF, 1e-6)
        assertEquals(planRor, onPlan.planRorFPerMin, 1e-6)
        assertEquals(0.0, onPlan.rorDeltaFPerMin!!, 1e-6)
        assertTrue(onPlan.tempWithinTolerance)
        assertTrue(onPlan.rorWithinTolerance)
        assertTrue(onPlan.withinTolerance)
        assertEquals(RoastPlan.PlanStatus.ON_PLAN, onPlan.status)

        val below = RoastPlan.feedback(plan, time, planTemp - rise * 0.10, planRor + 10.0)
        assertTrue(below.tempDeltaF < 0)
        assertTrue(below.rorDeltaFPerMin!! > 0)
        assertFalse(below.tempWithinTolerance)
        assertFalse(below.withinTolerance)

        val edgeInside = RoastPlan.feedback(plan, time, planTemp + rise * 0.05, planRor + 1.0, 0.075)
        assertTrue(edgeInside.tempWithinTolerance)
        assertTrue(edgeInside.rorWithinTolerance)
        assertTrue(abs(edgeInside.tempDeltaF) <= rise * 0.075 + 1e-9)
        assertEquals(RoastPlan.PlanStatus.ON_PLAN, edgeInside.status)
    }

    @Test
    fun `ror tolerance uses an absolute floor near drop`() {
        val plan = RoastPlan.build(60, 200.0, 660, 440.0)!!
        val nearDrop = 655
        val planRor = plan.rorAt(nearDrop)
        assertTrue(planRor < 2.0)

        // A 1.5°F/min difference is inside the 2°F/min floor even though it is a large
        // fraction of the tiny planned ROR near drop.
        val feedback = RoastPlan.feedback(plan, nearDrop, plan.tempAt(nearDrop), planRor + 1.5)
        assertTrue(feedback.rorWithinTolerance)
        assertEquals(RoastPlan.PlanStatus.ON_PLAN, feedback.status)
    }
}
