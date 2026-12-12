package com.example.firstcrack.ui.detail

import java.util.Locale
import kotlin.math.roundToInt

/**
 * Number of decimal places needed for the x-axis labels at [tickSpacing] minutes.
 * Whole-number spacing uses no decimals; fractional spacing keeps enough precision
 * to avoid rounding 2.5 to 2 or 3.
 */
internal fun axisLabelDecimals(tickSpacing: Float): Int = when {
    tickSpacing >= 1f && tickSpacing == tickSpacing.roundToInt().toFloat() -> 0
    tickSpacing >= 0.1f -> 1
    else -> 2
}

/**
 * Formats a minute label for the roast chart. Whole-number values drop the decimal
 * part, so a 2.5-minute tick spacing renders as 0, 2.5, 5, 7.5, 10 instead of
 * rounding 2.5 to 2.
 */
internal fun formatAxisMinutes(minutes: Float, decimals: Int): String {
    val formatted = String.format(Locale.US, "%.${decimals}f", minutes)
    return if (decimals > 0) formatted.trimEnd('0').trimEnd('.') else formatted
}
