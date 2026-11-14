package com.example.roastguide.domain.roast

import kotlin.math.abs

/**
 * Pure roast-planning and ROR math. All temperatures are °F and all times are seconds
 * from roast start (0:00 = charge/start) unless noted.
 */
object RoastPlan {

    /** Fraction of start ROR at the end of the plan (steadily declining, linear). */
    private const val END_ROR_FRACTION = 1.0 / 3.0

    data class Plan(
        val anchorTimeSec: Int,
        val anchorTempF: Double,
        val targetTimeSec: Int,
        val targetTempF: Double,
        val startRorFPerMin: Double,
        val endRorFPerMin: Double
    ) {
        private val durationSec: Double = (targetTimeSec - anchorTimeSec).toDouble()

        /** Planned temperature at [timeSec], clamped to the plan window. */
        fun tempAt(timeSec: Int): Double {
            if (durationSec <= 0.0) return targetTempF
            val t = timeSec.coerceIn(anchorTimeSec, targetTimeSec)
            val f = (t - anchorTimeSec) / durationSec // 0..1
            val rorAtF = startRorFPerMin + (endRorFPerMin - startRorFPerMin) * f
            val avgRorSoFar = (startRorFPerMin + rorAtF) / 2.0
            val minutes = (t - anchorTimeSec) / 60.0
            return anchorTempF + avgRorSoFar * minutes
        }

        /** Planned ROR (°F/min) at [timeSec], clamped to the plan window. */
        fun rorAt(timeSec: Int): Double {
            if (durationSec <= 0.0) return 0.0
            val t = timeSec.coerceIn(anchorTimeSec, targetTimeSec)
            val f = (t - anchorTimeSec) / durationSec
            return startRorFPerMin + (endRorFPerMin - startRorFPerMin) * f
        }
    }

    data class Feedback(
        val tempDeltaF: Double, // actual - plan (positive = above curve)
        val actualRorFPerMin: Double?,
        val planRorFPerMin: Double,
        val withinTolerance: Boolean
    )

    /**
     * Build a plan anchored at the turning point that hits [targetTempF] at [targetTimeSec]
     * with a steadily (linearly) declining ROR. Returns null if targets/anchor are unusable.
     */
    fun build(
        anchorTimeSec: Int,
        anchorTempF: Double,
        targetTimeSec: Int?,
        targetTempF: Double?
    ): Plan? {
        if (targetTimeSec == null || targetTempF == null) return null
        if (targetTimeSec <= anchorTimeSec) return null
        val durationMin = (targetTimeSec - anchorTimeSec) / 60.0
        if (durationMin <= 0.0) return null
        val avgRor = (targetTempF - anchorTempF) / durationMin
        if (avgRor <= 0.0) return null
        val k = END_ROR_FRACTION
        val startRor = 2.0 * avgRor / (1.0 + k)
        val endRor = startRor * k
        return Plan(
            anchorTimeSec = anchorTimeSec,
            anchorTempF = anchorTempF,
            targetTimeSec = targetTimeSec,
            targetTempF = targetTempF,
            startRorFPerMin = startRor,
            endRorFPerMin = endRor
        )
    }

    /** Actual ROR (°F/min) over the last interval, or null if not computable. */
    fun actualRorFPerMin(
        prevTimeSec: Int,
        prevTempF: Double,
        currTimeSec: Int,
        currTempF: Double
    ): Double? {
        val dt = currTimeSec - prevTimeSec
        if (dt <= 0) return null
        return (currTempF - prevTempF) / dt * 60.0
    }

    /**
     * Compare current state to [plan]. [toleranceFraction] defines the on-track band as a
     * fraction of the planned temperature rise from anchor to target (default 7.5%).
     */
    fun feedback(
        plan: Plan,
        currentTimeSec: Int,
        currentTempF: Double,
        actualRorFPerMin: Double?,
        toleranceFraction: Double = 0.075
    ): Feedback {
        val planTemp = plan.tempAt(currentTimeSec)
        val delta = currentTempF - planTemp
        val rise = abs(plan.targetTempF - plan.anchorTempF).coerceAtLeast(1.0)
        val within = abs(delta) <= rise * toleranceFraction
        return Feedback(
            tempDeltaF = delta,
            actualRorFPerMin = actualRorFPerMin,
            planRorFPerMin = plan.rorAt(currentTimeSec),
            withinTolerance = within
        )
    }
}
