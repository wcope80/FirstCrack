package com.example.roastguide.ui.detail

import android.graphics.Paint
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.roastguide.data.ExportService
import com.example.roastguide.data.RoastRepository
import com.example.roastguide.data.TemperatureUnit
import com.example.roastguide.data.local.RoastWithReadings
import com.example.roastguide.data.local.TemperatureReadingEntity
import com.example.roastguide.data.local.firstCrackSeconds
import com.example.roastguide.data.local.firstCrackTempF
import com.example.roastguide.domain.roast.RoastPlan
import com.example.roastguide.ui.theme.ReferenceCurve
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RoastDetailScreen(
    sessionId: Long,
    repository: RoastRepository,
    exportService: ExportService,
    temperatureUnit: TemperatureUnit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier
) {
    val roastWithReadings by repository.getSessionWithReadings(sessionId)
        .collectAsStateWithLifecycle(initialValue = null)

    val snackbarHostState = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    var showDeleteDialog by remember { mutableStateOf(false) }

    Scaffold(
        modifier = modifier,
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            CenterAlignedTopAppBar(
                title = { Text("Roast Details", fontWeight = FontWeight.Bold) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    }
                },
                actions = {
                    IconButton(onClick = {
                        roastWithReadings?.let { roast ->
                            scope.launch {
                                val result = exportService.exportToJson(roast)
                                result.onSuccess { path ->
                                    snackbarHostState.showSnackbar("Exported to $path")
                                }.onFailure { error ->
                                    snackbarHostState.showSnackbar("Export failed: ${error.message}")
                                }
                            }
                        }
                    }) {
                        Icon(Icons.Default.Share, contentDescription = "Export")
                    }
                    IconButton(onClick = { showDeleteDialog = true }) {
                        Icon(
                            Icons.Default.Delete,
                            contentDescription = "Delete",
                            tint = MaterialTheme.colorScheme.error
                        )
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.surface
                )
            )
        }
    ) { innerPadding ->
        val roast = roastWithReadings
        if (roast == null) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding),
                contentAlignment = Alignment.Center
            ) {
                CircularProgressIndicator()
            }
        } else {
            RoastDetailContent(
                roast = roast,
                temperatureUnit = temperatureUnit,
                modifier = Modifier.padding(innerPadding)
            )
        }

        if (showDeleteDialog) {
            AlertDialog(
                onDismissRequest = { showDeleteDialog = false },
                title = { Text("Delete Roast") },
                text = { Text("Are you sure you want to delete this roast? This cannot be undone.") },
                confirmButton = {
                    TextButton(
                        onClick = {
                            roastWithReadings?.let { roast ->
                                scope.launch {
                                    repository.deleteSession(roast.session)
                                    onBack()
                                }
                            }
                            showDeleteDialog = false
                        }
                    ) {
                        Text("Delete", color = MaterialTheme.colorScheme.error)
                    }
                },
                dismissButton = {
                    TextButton(onClick = { showDeleteDialog = false }) {
                        Text("Cancel")
                    }
                }
            )
        }
    }
}

@Composable
private fun RoastDetailContent(
    roast: RoastWithReadings,
    temperatureUnit: TemperatureUnit,
    modifier: Modifier = Modifier
) {
    val dateFormat = remember { SimpleDateFormat("MMMM dd, yyyy  h:mm a", Locale.US) }
    val minutes = roast.session.durationSeconds / 60
    val seconds = roast.session.durationSeconds % 60
    val firstCrackSeconds = roast.firstCrackSeconds()
    val firstCrackTempF = roast.firstCrackTempF()

    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        contentPadding = PaddingValues(vertical = 8.dp)
    ) {
        // Session Info Card
        item {
            Card(
                modifier = Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(
                    containerColor = MaterialTheme.colorScheme.surfaceVariant
                )
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp)
                ) {
                    Text(
                        text = roast.session.beanName,
                        style = MaterialTheme.typography.headlineSmall,
                        fontWeight = FontWeight.Bold
                    )
                    Spacer(Modifier.height(8.dp))
                    DetailRow("Date", dateFormat.format(Date(roast.session.roastDate)))
                    DetailRow("Duration", String.format("%02d:%02d", minutes, seconds))
                    DetailRow("Roast Level", roast.session.roastLevel)
                    roast.session.targetDurationSeconds?.let { targetSec ->
                        DetailRow("Target Time", String.format("%02d:%02d", targetSec / 60, targetSec % 60))
                    }
                    roast.session.targetDropTempF?.let { targetTemp ->
                        DetailRow("Target Drop Temp", temperatureUnit.format(targetTemp))
                    }
                    roast.session.chargeTempF?.let { chargeTemp ->
                        DetailRow("Charge Temp", temperatureUnit.format(chargeTemp))
                    }

                    val preBatchWeight = roast.session.preBatchWeightG
                    val postBatchWeight = roast.session.postBatchWeightG
                    preBatchWeight?.let {
                        DetailRow("Pre-Batch Weight", String.format(Locale.US, "%.1f g", it))
                    }
                    postBatchWeight?.let {
                        DetailRow("Post-Batch Weight", String.format(Locale.US, "%.1f g", it))
                    }
                    if (preBatchWeight != null && postBatchWeight != null && preBatchWeight > 0.0) {
                        val loss = preBatchWeight - postBatchWeight
                        DetailRow(
                            "Weight Loss",
                            String.format(
                                Locale.US,
                                "%.1f g (%.1f%%)",
                                loss,
                                loss / preBatchWeight * 100.0
                            )
                        )
                    }

                    val turningPoint = roast.readings.minByOrNull { it.timestampSeconds }
                    if (turningPoint != null) {
                        DetailRow(
                            "Turning Point",
                            "${formatDuration(turningPoint.timestampSeconds)}  •  " +
                                temperatureUnit.format(turningPoint.temperatureF)
                        )
                    }
                    firstCrackSeconds?.let { firstCrack ->
                        DetailRow(
                            "First Crack",
                            if (firstCrackTempF != null) {
                                "${formatDuration(firstCrack)}  •  " +
                                    temperatureUnit.format(firstCrackTempF)
                            } else {
                                formatDuration(firstCrack)
                            }
                        )
                        val devSeconds = (roast.session.durationSeconds - firstCrack).coerceAtLeast(0)
                        val pct = if (roast.session.durationSeconds > 0) {
                            devSeconds * 100.0 / roast.session.durationSeconds
                        } else {
                            0.0
                        }
                        DetailRow(
                            "Development Time",
                            "${formatDuration(devSeconds)} (${String.format(Locale.US, "%.1f%%", pct)})"
                        )
                    }

                    DetailRow("Readings", "${roast.readings.size} temperature points")
                    if (roast.session.notes.isNotBlank()) {
                        Spacer(Modifier.height(8.dp))
                        Text(
                            text = "Notes",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Text(
                            text = roast.session.notes,
                            style = MaterialTheme.typography.bodyMedium
                        )
                    }
                }
            }
        }

        // Temperature Curve
        if (roast.readings.size >= 2) {
            item {
                Text(
                    "Temperature Curve",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold
                )
            }
            item {
                Column {
                    TemperatureCurveChart(
                        readings = roast.readings,
                        firstCrackSeconds = firstCrackSeconds,
                        chargeTempF = roast.session.chargeTempF,
                        targetDropTempF = roast.session.targetDropTempF,
                        targetDurationSeconds = roast.session.targetDurationSeconds,
                        temperatureUnit = temperatureUnit,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(220.dp)
                    )
                    Spacer(Modifier.height(8.dp))
                    val hasTargetPlan = roast.session.targetDropTempF != null &&
                        roast.session.targetDurationSeconds != null
                    ChartLegend(
                        hasFirstCrack = firstCrackSeconds != null,
                        hasTargetPlan = hasTargetPlan
                    )
                }
            }
        }

        // Temperature Readings Table
        item {
            Text(
                "Temperature Log",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold
            )
        }

        item {
            Card(
                modifier = Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(
                    containerColor = MaterialTheme.colorScheme.surfaceVariant
                )
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 8.dp),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        "Time",
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        "Temperature",
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        }

        items(roast.readings) { reading ->
            ReadingRow(reading, temperatureUnit)
        }

        item { Spacer(Modifier.height(16.dp)) }
    }
}

@Composable
private fun DetailRow(label: String, value: String) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 2.dp),
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Text(
            text = value,
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = FontWeight.Medium
        )
    }
}

@Composable
private fun TemperatureCurveChart(
    readings: List<TemperatureReadingEntity>,
    firstCrackSeconds: Int?,
    chargeTempF: Double?,
    targetDropTempF: Double?,
    targetDurationSeconds: Int?,
    temperatureUnit: TemperatureUnit,
    modifier: Modifier = Modifier
) {
    val primaryColor = MaterialTheme.colorScheme.primary
    val referenceColor = ReferenceCurve
    val firstCrackColor = MaterialTheme.colorScheme.error
    val turningColor = MaterialTheme.colorScheme.onSurfaceVariant
    val gridColor = MaterialTheme.colorScheme.onSurfaceVariant

    Card(
        modifier = modifier,
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceVariant
        )
    ) {
        Canvas(
            modifier = Modifier
                .fillMaxSize()
                .padding(24.dp)
        ) {
            if (readings.isEmpty()) return@Canvas

            val sortedReadings = readings.sortedBy { it.timestampSeconds }
            val hasCharge = chargeTempF != null
            val chartStart = 0f

            val turningPoint = sortedReadings.first()
            val plan = RoastPlan.build(
                anchorTimeSec = turningPoint.timestampSeconds,
                anchorTempF = turningPoint.temperatureF,
                targetTimeSec = targetDurationSeconds,
                targetTempF = targetDropTempF
            )
            val planEndSec = plan?.targetTimeSec?.toFloat() ?: 0f
            val maxTime = maxOf(
                sortedReadings.maxOf { it.timestampSeconds }.toFloat(),
                (firstCrackSeconds ?: 0).toFloat(),
                planEndSec,
                1f
            )

            val referenceTemps = if (plan != null) {
                val samples = 24
                (0..samples).map { i ->
                    val t = plan.anchorTimeSec + ((plan.targetTimeSec - plan.anchorTimeSec) * i / samples)
                    temperatureUnit.fromFahrenheit(plan.tempAt(t)).toFloat()
                }
            } else {
                ReferenceProfile.mediumRoast.map {
                    temperatureUnit.fromFahrenheit(it.temperatureF.toDouble()).toFloat()
                }
            }
            val readingTemps = sortedReadings.map {
                temperatureUnit.fromFahrenheit(it.temperatureF).toFloat()
            }
            val chargeTempDisplay = chargeTempF?.let {
                temperatureUnit.fromFahrenheit(it).toFloat()
            }
            val allTemps = readingTemps + referenceTemps + listOfNotNull(chargeTempDisplay)
            val minTemp = (allTemps.minOrNull() ?: 0f) - 10f
            val maxTemp = (allTemps.maxOrNull() ?: 0f) + 10f
            val tempRange = (maxTemp - minTemp).coerceAtLeast(1f)

            val width = size.width
            val height = size.height
            val axisLabelHeight = 18.dp.toPx()
            val chartHeight = height - axisLabelHeight

            fun mapPoint(timeSeconds: Float, tempF: Float): Offset {
                val x = ((timeSeconds - chartStart) / (maxTime - chartStart).coerceAtLeast(1f)) * width
                val y = chartHeight - ((tempF - minTemp) / tempRange) * chartHeight
                return Offset(x, y)
            }

            // Grid lines
            val gridLines = 4
            for (i in 0..gridLines) {
                val y = chartHeight - (chartHeight * i / gridLines)
                drawLine(
                    color = gridColor.copy(alpha = 0.2f),
                    start = Offset(0f, y),
                    end = Offset(width, y),
                    strokeWidth = 1f
                )
            }

            // Reference/target plan curve.
            val referencePoints = if (plan != null) {
                val samples = 24
                (0..samples).map { i ->
                    val t = plan.anchorTimeSec + ((plan.targetTimeSec - plan.anchorTimeSec) * i / samples)
                    mapPoint(
                        timeSeconds = t.toFloat(),
                        tempF = temperatureUnit.fromFahrenheit(plan.tempAt(t)).toFloat()
                    )
                }
            } else {
                val referenceStart = sortedReadings.first().timestampSeconds.toFloat()
                val referenceSpan = (maxTime - referenceStart).coerceAtLeast(1f)
                ReferenceProfile.mediumRoast.map { point ->
                    mapPoint(
                        timeSeconds = referenceStart + point.progress * referenceSpan,
                        tempF = temperatureUnit.fromFahrenheit(point.temperatureF.toDouble()).toFloat()
                    )
                }
            }
            drawPath(
                path = smoothPath(referencePoints),
                color = referenceColor,
                style = Stroke(
                    width = 2.dp.toPx(),
                    cap = StrokeCap.Round,
                    pathEffect = PathEffect.dashPathEffect(
                        floatArrayOf(10.dp.toPx(), 7.dp.toPx())
                    )
                )
            )

            // Actual roast curve (smoothed), starting from charge temp at 0:00 when available.
            val actualReadingsPoints = sortedReadings.map { reading ->
                mapPoint(
                    timeSeconds = reading.timestampSeconds.toFloat(),
                    tempF = temperatureUnit.fromFahrenheit(reading.temperatureF).toFloat()
                )
            }
            val actualPoints = if (hasCharge) {
                listOf(mapPoint(0f, chargeTempDisplay!!)) + actualReadingsPoints
            } else {
                actualReadingsPoints
            }
            drawPath(
                path = smoothPath(actualPoints),
                color = primaryColor,
                style = Stroke(width = 3.dp.toPx(), cap = StrokeCap.Round)
            )

            // First crack marker.
            firstCrackSeconds?.let { seconds ->
                val x = ((seconds.toFloat() - chartStart) / (maxTime - chartStart).coerceAtLeast(1f)) * width
                drawLine(
                    color = firstCrackColor.copy(alpha = 0.8f),
                    start = Offset(x, 0f),
                    end = Offset(x, chartHeight),
                    strokeWidth = 1.5.dp.toPx(),
                    pathEffect = PathEffect.dashPathEffect(
                        floatArrayOf(6.dp.toPx(), 6.dp.toPx())
                    )
                )
            }

            // Reading dots, with a ring around the turning point (first recorded reading).
            val turningPointIndex = if (hasCharge) 1 else 0
            actualPoints.forEachIndexed { index, point ->
                drawCircle(
                    color = primaryColor,
                    radius = 4.dp.toPx(),
                    center = point
                )
                if (index == turningPointIndex) {
                    drawCircle(
                        color = turningColor,
                        radius = 8.dp.toPx(),
                        center = point,
                        style = Stroke(width = 2.dp.toPx())
                    )
                }
            }

            // X-axis time labels in minutes.
            val totalMinutes = maxTime / 60f
            val tickCount = 4
            val tickSpacing = totalMinutes / tickCount
            val decimals = when {
                tickSpacing >= 1f -> 0
                tickSpacing >= 0.1f -> 1
                else -> 2
            }
            val axisPaint = Paint().apply {
                color = gridColor.copy(alpha = 0.8f).toArgb()
                textSize = 10.sp.toPx()
                isAntiAlias = true
            }
            for (i in 0..tickCount) {
                val fraction = i.toFloat() / tickCount
                val x = fraction * width
                val minutes = totalMinutes * fraction
                val label = String.format(Locale.US, "%.${decimals}f", minutes) +
                    if (i == tickCount) " min" else ""
                axisPaint.textAlign = when (i) {
                    0 -> Paint.Align.LEFT
                    tickCount -> Paint.Align.RIGHT
                    else -> Paint.Align.CENTER
                }
                drawLine(
                    color = gridColor.copy(alpha = 0.4f),
                    start = Offset(x, chartHeight),
                    end = Offset(x, chartHeight + 4.dp.toPx()),
                    strokeWidth = 1f
                )
                drawContext.canvas.nativeCanvas.drawText(
                    label,
                    x,
                    height - 4.dp.toPx(),
                    axisPaint
                )
            }
        }
    }
}

@Composable
private fun ChartLegend(hasFirstCrack: Boolean, hasTargetPlan: Boolean) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            LegendItem("This roast", MaterialTheme.colorScheme.primary)
            LegendItem(
                if (hasTargetPlan) "Target plan" else "Reference",
                ReferenceCurve,
                dashed = true
            )
        }
        Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            LegendItem("Turning point", MaterialTheme.colorScheme.onSurfaceVariant, ring = true)
            if (hasFirstCrack) {
                LegendItem("First crack", MaterialTheme.colorScheme.error, dashed = true)
            }
        }
    }
}

@Composable
private fun LegendItem(
    label: String,
    color: Color,
    dashed: Boolean = false,
    ring: Boolean = false
) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Canvas(modifier = Modifier.size(16.dp)) {
            if (ring) {
                drawCircle(
                    color = color,
                    radius = size.minDimension / 3f,
                    style = Stroke(width = 2.dp.toPx())
                )
            } else {
                drawLine(
                    color = color,
                    start = Offset(0f, size.height / 2f),
                    end = Offset(size.width, size.height / 2f),
                    strokeWidth = 2.dp.toPx(),
                    pathEffect = if (dashed) {
                        PathEffect.dashPathEffect(
                            floatArrayOf(4.dp.toPx(), 3.dp.toPx())
                        )
                    } else {
                        null
                    }
                )
            }
        }
        Spacer(Modifier.width(6.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

private fun smoothPath(points: List<Offset>): Path {
    val path = Path()
    if (points.isEmpty()) return path

    path.moveTo(points.first().x, points.first().y)
    if (points.size == 1) return path

    for (i in 0 until points.lastIndex) {
        val previous = if (i > 0) points[i - 1] else points[i]
        val current = points[i]
        val next = points[i + 1]
        val following = if (i + 2 <= points.lastIndex) points[i + 2] else next

        val control1 = Offset(
            current.x + (next.x - previous.x) / 6f,
            current.y + (next.y - previous.y) / 6f
        )
        val control2 = Offset(
            next.x - (following.x - current.x) / 6f,
            next.y - (following.y - current.y) / 6f
        )
        path.cubicTo(control1.x, control1.y, control2.x, control2.y, next.x, next.y)
    }
    return path
}

private fun formatDuration(totalSeconds: Int): String {
    val minutes = totalSeconds / 60
    val seconds = totalSeconds % 60
    return String.format("%02d:%02d", minutes, seconds)
}

@Composable
private fun ReadingRow(reading: TemperatureReadingEntity, temperatureUnit: TemperatureUnit) {
    val minutes = reading.timestampSeconds / 60
    val seconds = reading.timestampSeconds % 60

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 6.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column {
            if (reading.isFirstCrack) {
                Text(
                    text = "First Crack",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.tertiary,
                    fontWeight = FontWeight.SemiBold
                )
            }
            Text(
                text = String.format("%02d:%02d", minutes, seconds),
                fontFamily = FontFamily.Monospace,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Text(
            text = temperatureUnit.format(reading.temperatureF),
            style = MaterialTheme.typography.bodyLarge,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.primary
        )
    }
}
