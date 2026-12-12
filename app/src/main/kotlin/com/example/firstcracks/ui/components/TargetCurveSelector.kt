package com.example.firstcracks.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.example.firstcracks.domain.roast.RoastPlan
import java.util.Locale

@Composable
fun TargetCurveSelector(
    exponent: Double,
    onExponentChange: (Double) -> Unit,
    modifier: Modifier = Modifier
) {
    val safeExponent = RoastPlan.sanitizeCurveExponent(exponent)
    Column(
        modifier = modifier,
        verticalArrangement = Arrangement.spacedBy(2.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text("Curve Aggressiveness", style = MaterialTheme.typography.labelMedium)
            Text(
                text = "${targetCurveExponentLabel(safeExponent)}  •  " +
                    formatTargetCurveExponent(safeExponent),
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.primary
            )
        }
        Slider(
            value = safeExponent.toFloat(),
            onValueChange = { value ->
                onExponentChange(RoastPlan.sanitizeCurveExponent(value.toDouble()))
            },
            valueRange = RoastPlan.MIN_CURVE_EXPONENT.toFloat()..
                RoastPlan.MAX_CURVE_EXPONENT.toFloat(),
            modifier = Modifier.fillMaxWidth()
        )
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = "Gentler",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Text(
                text = "Steeper",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Text(
            text = "Higher values rise faster early and flatten near the drop.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

fun formatTargetCurveExponent(exponent: Double): String =
    String.format(Locale.US, "%.2f", RoastPlan.sanitizeCurveExponent(exponent))

fun targetCurveExponentLabel(exponent: Double): String {
    val safeExponent = RoastPlan.sanitizeCurveExponent(exponent)
    return when {
        safeExponent < 1.7 -> "Gentle"
        safeExponent < 2.05 -> "Balanced"
        else -> "Steep"
    }
}
