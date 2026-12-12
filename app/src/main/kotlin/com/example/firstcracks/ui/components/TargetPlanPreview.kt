package com.example.firstcracks.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.dp
import com.example.firstcracks.data.TemperatureUnit
import com.example.firstcracks.domain.roast.RoastPlan
import com.example.firstcracks.ui.theme.ReferenceCurve
import java.util.Locale

/**
 * Compact target-plan preview for the setup screen. Uses a provisional turning point
 * because the live turning point is not known until the roast begins.
 */
@Composable
fun TargetPlanPreview(
    plan: RoastPlan.Plan,
    unit: TemperatureUnit,
    modifier: Modifier = Modifier
) {
    val referenceColor = ReferenceCurve
    val gridColor = MaterialTheme.colorScheme.onSurfaceVariant
    val points = remember(plan, unit) {
        plan.sampleTimes(stepSec = 10, minSamples = 16, maxSamples = 120).map { timeSec ->
            timeSec to unit.fromFahrenheit(plan.tempAt(timeSec)).toFloat()
        }
    }

    Card(
        modifier = modifier,
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceVariant
        )
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Target Plan Preview",
                    style = MaterialTheme.typography.titleSmall
                )
                Text(
                    text = "Estimated",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.primary
                )
            }

            Canvas(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(72.dp)
            ) {
                if (points.size < 2) return@Canvas

                val minTemp = points.minOf { it.second } - 4f
                val maxTemp = points.maxOf { it.second } + 4f
                val tempRange = (maxTemp - minTemp).coerceAtLeast(1f)
                val duration = plan.durationSec.toFloat().coerceAtLeast(1f)

                val mapped = points.map { (timeSec, temp) ->
                    val x = ((timeSec - plan.anchorTimeSec) / duration) * size.width
                    val y = size.height - ((temp - minTemp) / tempRange) * size.height
                    Offset(x, y)
                }

                for (i in 0..2) {
                    val y = size.height * i / 2f
                    drawLine(
                        color = gridColor.copy(alpha = 0.18f),
                        start = Offset(0f, y),
                        end = Offset(size.width, y),
                        strokeWidth = 1f
                    )
                }

                val path = Path().apply {
                    mapped.forEachIndexed { index, point ->
                        if (index == 0) moveTo(point.x, point.y) else lineTo(point.x, point.y)
                    }
                }
                val fillPath = Path().apply {
                    addPath(path)
                    lineTo(size.width, size.height)
                    lineTo(0f, size.height)
                    close()
                }
                drawPath(
                    path = fillPath,
                    color = referenceColor.copy(alpha = 0.08f)
                )
                drawLine(
                    color = gridColor.copy(alpha = 0.16f),
                    start = mapped.first(),
                    end = mapped.last(),
                    strokeWidth = 1.dp.toPx(),
                    pathEffect = PathEffect.dashPathEffect(
                        floatArrayOf(4.dp.toPx(), 5.dp.toPx())
                    )
                )
                drawPath(
                    path = path,
                    color = referenceColor,
                    style = Stroke(
                        width = 2.dp.toPx(),
                        cap = StrokeCap.Round,
                        pathEffect = PathEffect.dashPathEffect(
                            floatArrayOf(7.dp.toPx(), 5.dp.toPx())
                        )
                    )
                )
                drawCircle(
                    color = referenceColor,
                    radius = 3.dp.toPx(),
                    center = mapped.first()
                )
                drawCircle(
                    color = referenceColor,
                    radius = 3.dp.toPx(),
                    center = mapped.last()
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = "TP ${formatPreviewTime(plan.anchorTimeSec)} • ${unit.format(plan.anchorTempF)}",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Text(
                    text = "Drop ${formatPreviewTime(plan.targetTimeSec)} • ${unit.format(plan.targetTempF)}",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

private fun formatPreviewTime(totalSeconds: Int): String =
    String.format(Locale.US, "%d:%02d", totalSeconds / 60, totalSeconds % 60)
