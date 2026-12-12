package com.example.firstcracks.domain.roast

import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.pow
import kotlin.math.roundToInt

/**
 * Pure roast-planning and ROR math. All temperatures are °F and all times are seconds
 * from roast start (0:00 = charge/start) unless noted.
 *
 * The target plan is a power-eased temperature curve:
 *
 *     u = (t - t_tp) / (t_end - t_tp), clamped to 0..1
 *     T(u) = T_tp + (T_end - T_tp) * (1 - (1 - u)^p)
 *
 * It starts exactly at the turning point, ends exactly at the target drop, and has a
 * smoothly declining ROR that reaches zero at drop. The default exponent (1.85) gives
 * a front-loaded curve; p = 2.0 produces a perfectly linear ROR decline.
 */
object RoastPlan {

    const val DEFAULT_CURVE_EXPONENT = 1.85
    const val MIN_CURVE_EXPONENT = 1.5
    const val MAX_CURVE_EXPONENT = 2.2

    /**
     * Provisional anchors for the setup-screen target-plan preview before the real turning
     * point is known. The preview estimates the turning-point temperature as half of the
     * charge temperature.
     */
    const val DEFAULT_PROVISIONAL_TP_TIME_SEC = 60

    data class Plan(
        val anchorTimeSec: Int,
        val anchorTempF: Double,
        val targetTimeSec: Int,
        val targetTempF: Double,
        val curveExponent: Double = DEFAULT_CURVE_EXPONENT
    ) {
        val durationSec: Double = (targetTimeSec - anchorTimeSec).toDouble()
        val temperatureRiseF: Double = targetTempF - anchorTempF

        /** Average planned ROR from anchor to target (°F/min). */
        val averageRorFPerMin: Double =
            if (durationSec > 0.0) temperatureRiseF / (durationSec / 60.0) else 0.0

        /** Planned ROR immediately after the anchor (°F/min). */
        val startRorFPerMin: Double = averageRorFPerMin * curveExponent

        /** The power curve tapers to zero ROR at the target. */
        val endRorFPerMin: Double = 0.0

        private fun progressAt(timeSec: Int): Double {
            if (durationSec <= 0.0) return 1.0
            return ((timeSec - anchorTimeSec) / durationSec).coerceIn(0.0, 1.0)
        }

        /** Planned temperature at [timeSec], clamped to the plan window. */
        fun tempAt(timeSec: Int): Double {
            if (durationSec <= 0.0) return targetTempF
            val u = progressAt(timeSec)
            if (u <= 0.0) return anchorTempF
            if (u >= 1.0) return targetTempF
            return anchorTempF + temperatureRiseF * (1.0 - (1.0 - u).pow(curveExponent))
        }

        /** Planned ROR (°F/min) at [timeSec], clamped to the plan window. */
        fun rorAt(timeSec: Int): Double {
            if (durationSec <= 0.0) return 0.0
            val u = progressAt(timeSec)
            if (u >= 1.0) return 0.0
            return startRorFPerMin * (1.0 - u).pow(curveExponent - 1.0)
        }

        /**
         * Evenly spaced sample times for drawing the plan, including both anchors.
         * Uses roughly [stepSec] between points, with bounds on the point count.
         */
        fun sampleTimes(
            stepSec: Int = 12,
            minSamples: Int = 24,
            maxSamples: Int = 240
        ): List<Int> {
            if (durationSec <= 0.0) return listOf(anchorTimeSec, targetTimeSec)
            val step = stepSec.coerceAtLeast(1)
            val minCount = minSamples.coerceAtLeast(1)
            val maxCount = maxSamples.coerceAtLeast(minCount)
            val needed = ceil(durationSec / step).toInt().coerceAtLeast(minCount)
            val intervals = needed.coerceAtMost(maxCount)
            return (0..intervals).map { i ->
                when (i) {
                    0 -> anchorTimeSec
                    intervals -> targetTimeSec
                    else -> (anchorTimeSec + durationSec * i / intervals).roundToInt()
                }
            }
        }
    }

    enum class PlanStatus {
        ON_PLAN,
        CATCHING_UP,
        COOLING_BACK,
        HOLDING_BELOW,
        HOLDING_ABOVE,
        FALLING_BEHIND,
        RUNNING_HOT,
        ROR_HIGH,
        ROR_LOW,
        INSUFFICIENT_DATA
    }

    data class Feedback(
        val status: PlanStatus,
        val tempDeltaF: Double, // actual - plan (positive = above curve)
        val actualRorFPerMin: Double?,
        val planRorFPerMin: Double,
        val rorDeltaFPerMin: Double?,
        val tempWithinTolerance: Boolean,
        val rorWithinTolerance: Boolean
    ) {
        val withinTolerance: Boolean get() = status == PlanStatus.ON_PLAN
        val gapRateFPerMin: Double? get() = rorDeltaFPerMin
    }

    /** Clamp an exponent to the supported range; non-finite values fall back to the default. */
    fun sanitizeCurveExponent(value: Double): Double =
        if (!value.isFinite()) DEFAULT_CURVE_EXPONENT
        else value.coerceIn(MIN_CURVE_EXPONENT, MAX_CURVE_EXPONENT)

    /**
     * Build the setup-screen preview plan using the provisional turning point. The
     * provisional turning-point temperature is half of [chargeTempF]. Returns null when
     * the charge or targets are missing or unusable, or when the target time is not after
     * the provisional turning point.
     */
    fun buildProvisional(
        chargeTempF: Double?,
        targetTimeSec: Int?,
        targetTempF: Double?,
        curveExponent: Double = DEFAULT_CURVE_EXPONENT
    ): Plan? {
        val anchorTempF = provisionalTurningPointTempF(chargeTempF) ?: return null
        return build(
            anchorTimeSec = DEFAULT_PROVISIONAL_TP_TIME_SEC,
            anchorTempF = anchorTempF,
            targetTimeSec = targetTimeSec,
            targetTempF = targetTempF,
            curveExponent = curveExponent
        )
    }

    /** Estimate the turning-point temperature as half of the charge temperature. */
    fun provisionalTurningPointTempF(chargeTempF: Double?): Double? =
        chargeTempF?.takeIf { it.isFinite() && it > 0.0 }?.let { it / 2.0 }

    /**
     * Build a plan anchored at the turning point that hits [targetTempF] at [targetTimeSec]
     * with a smoothly declining ROR. Returns null if targets/anchor are unusable.
     */
    fun build(
        anchorTimeSec: Int,
        anchorTempF: Double,
        targetTimeSec: Int?,
        targetTempF: Double?,
        curveExponent: Double = DEFAULT_CURVE_EXPONENT
    ): Plan? {
        if (targetTimeSec == null || targetTempF == null) return null
        if (targetTimeSec <= anchorTimeSec) return null
        val durationMin = (targetTimeSec - anchorTimeSec) / 60.0
        if (durationMin <= 0.0) return null
        val avgRor = (targetTempF - anchorTempF) / durationMin
        if (avgRor <= 0.0) return null
        return Plan(
            anchorTimeSec = anchorTimeSec,
            anchorTempF = anchorTempF,
            targetTimeSec = targetTimeSec,
            targetTempF = targetTempF,
            curveExponent = sanitizeCurveExponent(curveExponent)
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

    /** Absolute ROR tolerance floor (°F/min); tiny gaps near drop are not over-interpreted. */
    const val ROR_TOLERANCE_FLOOR_F_PER_MIN = 2.0

    /** ROR tolerance as a fraction of the planned ROR. */
    const val ROR_TOLERANCE_FRACTION = 0.15

    /** Minimum ROR difference (°F/min) before a gap is considered closing or growing. */
    const val TREND_THRESHOLD_FLOOR_F_PER_MIN = 1.0

    /** Trend threshold as a fraction of the planned ROR. */
    const val TREND_THRESHOLD_FRACTION = 0.03

    /**
     * Compare current state to [plan] with ROR as the primary signal and temperature as
     * context. [toleranceFraction] defines the on-track temperature band as a fraction of
     * the planned rise from anchor to target (default 7.5%). [actualRorFPerMin] is expected
     * to be smoothed by the caller; null means there is not enough data to judge.
     */
    fun feedback(
        plan: Plan,
        currentTimeSec: Int,
        currentTempF: Double,
        actualRorFPerMin: Double?,
        toleranceFraction: Double = 0.075,
        rorToleranceFraction: Double = ROR_TOLERANCE_FRACTION,
        rorToleranceFloorFPerMin: Double = ROR_TOLERANCE_FLOOR_F_PER_MIN,
        trendThresholdFloorFPerMin: Double = TREND_THRESHOLD_FLOOR_F_PER_MIN
    ): Feedback {
        val planTemp = plan.tempAt(currentTimeSec)
        val tempDelta = currentTempF - planTemp
        val rise = abs(plan.targetTempF - plan.anchorTempF).coerceAtLeast(1.0)
        val tempWithin = abs(tempDelta) <= rise * toleranceFraction

        val planRor = plan.rorAt(currentTimeSec)
        val rorDelta = actualRorFPerMin?.let { it - planRor }
        val rorTolerance = maxOf(
            rorToleranceFloorFPerMin,
            abs(planRor) * rorToleranceFraction
        )
        val trendThreshold = maxOf(
            trendThresholdFloorFPerMin,
            abs(planRor) * TREND_THRESHOLD_FRACTION
        )
        val rorWithin = rorDelta != null && abs(rorDelta) <= rorTolerance

        val status = when {
            actualRorFPerMin == null || rorDelta == null -> PlanStatus.INSUFFICIENT_DATA
            tempWithin && rorWithin -> PlanStatus.ON_PLAN
            tempWithin -> if (rorDelta > rorTolerance) PlanStatus.ROR_HIGH else PlanStatus.ROR_LOW
            tempDelta < 0.0 -> when {
                rorDelta > trendThreshold -> PlanStatus.CATCHING_UP
                rorDelta < -trendThreshold -> PlanStatus.FALLING_BEHIND
                else -> PlanStatus.HOLDING_BELOW
            }
            else -> when {
                rorDelta < -trendThreshold -> PlanStatus.COOLING_BACK
                rorDelta > trendThreshold -> PlanStatus.RUNNING_HOT
                else -> PlanStatus.HOLDING_ABOVE
            }
        }

        return Feedback(
            status = status,
            tempDeltaF = tempDelta,
            actualRorFPerMin = actualRorFPerMin,
            planRorFPerMin = planRor,
            rorDeltaFPerMin = rorDelta,
            tempWithinTolerance = tempWithin,
            rorWithinTolerance = rorWithin
        )
    }
}
