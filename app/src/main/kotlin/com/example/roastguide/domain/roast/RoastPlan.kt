package com.example.roastguide.domain.roast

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

    data class Feedback(
        val tempDeltaF: Double, // actual - plan (positive = above curve)
        val actualRorFPerMin: Double?,
        val planRorFPerMin: Double,
        val withinTolerance: Boolean
    )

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
