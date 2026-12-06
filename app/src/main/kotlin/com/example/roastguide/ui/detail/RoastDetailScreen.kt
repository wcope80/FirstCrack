package com.example.roastguide.ui.detail

import android.graphics.Paint
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Save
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
import androidx.compose.ui.text.input.KeyboardType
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
import com.example.roastguide.domain.roast.parseTargetDurationSeconds
import com.example.roastguide.ui.components.TargetCurveSelector
import com.example.roastguide.ui.components.formatTargetCurveExponent
import com.example.roastguide.ui.components.targetCurveExponentLabel
import com.example.roastguide.ui.theme.ReferenceCurve
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.roundToInt

private data class EditableReading(
    val id: Long,
    val timestampInput: String,
    val tempInput: String,
    val isFirstCrack: Boolean
)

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
    var isEditing by remember { mutableStateOf(false) }
    var editBeanName by remember { mutableStateOf("") }
    var editRoastLevel by remember { mutableStateOf("Medium") }
    var editNotes by remember { mutableStateOf("") }
    var editPreBatchWeight by remember { mutableStateOf("") }
    var editPostBatchWeight by remember { mutableStateOf("") }
    var editChargeTemp by remember { mutableStateOf("") }
    var editTargetTemp by remember { mutableStateOf("") }
    var editTargetTime by remember { mutableStateOf("") }
    var editTargetCurveExponent by remember {
        mutableStateOf(RoastPlan.DEFAULT_CURVE_EXPONENT)
    }
    var editDuration by remember { mutableStateOf("") }
    var editReadings by remember { mutableStateOf<List<EditableReading>>(emptyList()) }
    var deletedReadingIds by remember { mutableStateOf<Set<Long>>(emptySet()) }

    fun populateEditFields(roast: RoastWithReadings) {
        val session = roast.session
        editBeanName = session.beanName
        editRoastLevel = session.roastLevel.ifBlank { "Medium" }
        editNotes = session.notes
        editPreBatchWeight = session.preBatchWeightG?.let { formatWeightValue(it) } ?: ""
        editPostBatchWeight = session.postBatchWeightG?.let { formatWeightValue(it) } ?: ""
        editChargeTemp = session.chargeTempF?.let { formatTempInputValue(it, temperatureUnit) } ?: ""
        editTargetTemp = session.targetDropTempF?.let { formatTempInputValue(it, temperatureUnit) } ?: ""
        editTargetTime = session.targetDurationSeconds?.let { formatDuration(it) } ?: ""
        editTargetCurveExponent = RoastPlan.sanitizeCurveExponent(session.targetCurveExponent)
        editDuration = formatDuration(session.durationSeconds)
        deletedReadingIds = emptySet()
        editReadings = roast.readings.sortedBy { it.timestampSeconds }.map { reading ->
            EditableReading(
                id = reading.id,
                timestampInput = formatDuration(reading.timestampSeconds),
                tempInput = formatTempInputValue(reading.temperatureF, temperatureUnit),
                isFirstCrack = reading.isFirstCrack
            )
        }
    }

    fun saveEdits(roast: RoastWithReadings) {
        val beanName = editBeanName.trim()
        if (beanName.isEmpty()) {
            scope.launch { snackbarHostState.showSnackbar("Bean name is required") }
            return
        }
        val targetDuration = editTargetTime.trim().takeIf { it.isNotEmpty() }?.let { parseTargetDurationSeconds(it) }
        if (editTargetTime.trim().isNotEmpty() && targetDuration == null) {
            scope.launch { snackbarHostState.showSnackbar("Target time must be MM:SS") }
            return
        }
        val duration = parseTargetDurationSeconds(editDuration.trim())
        if (duration == null || duration <= 0) {
            scope.launch { snackbarHostState.showSnackbar("Duration must be MM:SS") }
            return
        }

        val activeReadings = editReadings.filterNot { it.id in deletedReadingIds }
        val updatedReadings = mutableListOf<TemperatureReadingEntity>()
        for (draft in activeReadings) {
            val ts = parseTargetDurationSeconds(draft.timestampInput.trim())
            if (ts == null) {
                scope.launch { snackbarHostState.showSnackbar("Reading time must be MM:SS") }
                return
            }
            val temp = draft.tempInput.trim().toDoubleOrNull()
            if (temp == null) {
                scope.launch { snackbarHostState.showSnackbar("Reading temperature is invalid") }
                return
            }
            val original = roast.readings.firstOrNull { it.id == draft.id } ?: continue
            updatedReadings += original.copy(
                timestampSeconds = ts,
                temperatureF = temperatureUnit.toFahrenheit(temp),
                isFirstCrack = draft.isFirstCrack
            )
        }
        if (updatedReadings.count { it.isFirstCrack } > 1) {
            scope.launch { snackbarHostState.showSnackbar("Only one reading can be marked First Crack") }
            return
        }

        val updated = roast.session.copy(
            beanName = beanName,
            roastLevel = editRoastLevel,
            notes = editNotes.trim(),
            durationSeconds = duration,
            preBatchWeightG = editPreBatchWeight.toDoubleOrNull(),
            postBatchWeightG = editPostBatchWeight.toDoubleOrNull(),
            chargeTempF = editChargeTemp.toDoubleOrNull()?.let { temperatureUnit.toFahrenheit(it) },
            targetDropTempF = editTargetTemp.toDoubleOrNull()?.let { temperatureUnit.toFahrenheit(it) },
            targetDurationSeconds = targetDuration,
            targetCurveExponent = RoastPlan.sanitizeCurveExponent(editTargetCurveExponent)
        )
        scope.launch {
            repository.updateSession(updated)
            if (updatedReadings.isNotEmpty()) repository.updateReadings(updatedReadings)
            if (deletedReadingIds.isNotEmpty()) repository.deleteReadingsByIds(deletedReadingIds.toList())
            isEditing = false
            snackbarHostState.showSnackbar("Roast updated")
        }
    }

    Scaffold(
        modifier = modifier,
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            CenterAlignedTopAppBar(
                title = { Text(if (isEditing) "Edit Roast" else "Roast Details", fontWeight = FontWeight.Bold) },
                navigationIcon = {
                    IconButton(onClick = {
                        if (isEditing) isEditing = false else onBack()
                    }) {
                        Icon(
                            if (isEditing) Icons.Default.Close else Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = if (isEditing) "Cancel edit" else "Back"
                        )
                    }
                },
                actions = {
                    if (isEditing) {
                        IconButton(onClick = { roastWithReadings?.let { saveEdits(it) } }) {
                            Icon(Icons.Default.Save, contentDescription = "Save")
                        }
                    } else {
                        IconButton(onClick = {
                            roastWithReadings?.let { roast ->
                                populateEditFields(roast)
                                isEditing = true
                            }
                        }) {
                            Icon(Icons.Default.Edit, contentDescription = "Edit")
                        }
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
        } else if (isEditing) {
            RoastEditContent(
                beanName = editBeanName,
                onBeanNameChange = { editBeanName = it },
                roastLevel = editRoastLevel,
                onRoastLevelChange = { editRoastLevel = it },
                duration = editDuration,
                onDurationChange = { editDuration = it },
                preBatchWeight = editPreBatchWeight,
                onPreBatchWeightChange = { editPreBatchWeight = it },
                postBatchWeight = editPostBatchWeight,
                onPostBatchWeightChange = { editPostBatchWeight = it },
                chargeTemp = editChargeTemp,
                onChargeTempChange = { editChargeTemp = it },
                targetTemp = editTargetTemp,
                onTargetTempChange = { editTargetTemp = it },
                targetTime = editTargetTime,
                onTargetTimeChange = { editTargetTime = it },
                targetCurveExponent = editTargetCurveExponent,
                onTargetCurveExponentChange = { editTargetCurveExponent = it },
                notes = editNotes,
                onNotesChange = { editNotes = it },
                readings = editReadings,
                deletedReadingIds = deletedReadingIds,
                onReadingsChange = { editReadings = it },
                onDeletedReadingIdsChange = { deletedReadingIds = it },
                temperatureUnit = temperatureUnit,
                modifier = Modifier.padding(innerPadding)
            )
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
    val targetPlan = roast.readings.minByOrNull { it.timestampSeconds }?.let { turningPoint ->
        RoastPlan.build(
            anchorTimeSec = turningPoint.timestampSeconds,
            anchorTempF = turningPoint.temperatureF,
            targetTimeSec = roast.session.targetDurationSeconds,
            targetTempF = roast.session.targetDropTempF,
            curveExponent = roast.session.targetCurveExponent
        )
    }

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
                    if (roast.session.targetDropTempF != null ||
                        roast.session.targetDurationSeconds != null
                    ) {
                        DetailRow(
                            "Curve Aggressiveness",
                            "${targetCurveExponentLabel(roast.session.targetCurveExponent)} " +
                                "(${formatTargetCurveExponent(roast.session.targetCurveExponent)})"
                        )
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
                        targetPlan = targetPlan,
                        temperatureUnit = temperatureUnit,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(220.dp)
                    )
                    Spacer(Modifier.height(8.dp))
                    ChartLegend(
                        hasFirstCrack = firstCrackSeconds != null,
                        hasTargetPlan = targetPlan != null
                    )
                    if (targetPlan == null &&
                        roast.session.targetDropTempF != null &&
                        roast.session.targetDurationSeconds != null
                    ) {
                        Spacer(Modifier.height(4.dp))
                        Text(
                            text = "Target plan needs a target time after the turning point " +
                                "and a higher drop temp.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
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
    targetPlan: RoastPlan.Plan?,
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

            val plan = targetPlan
            val planEndSec = plan?.targetTimeSec?.toFloat() ?: 0f
            val maxTime = maxOf(
                sortedReadings.maxOf { it.timestampSeconds }.toFloat(),
                (firstCrackSeconds ?: 0).toFloat(),
                planEndSec,
                1f
            )

            val planPoints = plan?.let { activePlan ->
                activePlan.sampleTimes().map { timeSec ->
                    timeSec.toFloat() to temperatureUnit
                        .fromFahrenheit(activePlan.tempAt(timeSec))
                        .toFloat()
                }
            }.orEmpty()
            val referenceTemps = if (plan != null) {
                planPoints.map { it.second }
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
                planPoints.map { (timeSec, tempF) ->
                    mapPoint(timeSeconds = timeSec, tempF = tempF)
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
                path = if (plan != null) polylinePath(referencePoints) else smoothPath(referencePoints),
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

private fun polylinePath(points: List<Offset>): Path {
    val path = Path()
    if (points.isEmpty()) return path

    path.moveTo(points.first().x, points.first().y)
    for (i in 1 until points.size) {
        path.lineTo(points[i].x, points[i].y)
    }
    return path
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

private val DETAIL_ROAST_LEVELS = listOf(
    "Light", "Light-Medium", "Medium", "Medium-Dark", "Dark", "Vienna", "French", "Italian"
)

private fun formatDuration(totalSeconds: Int): String {
    val minutes = totalSeconds / 60
    val seconds = totalSeconds % 60
    return String.format("%02d:%02d", minutes, seconds)
}

private fun formatWeightValue(value: Double): String =
    if (value % 1.0 == 0.0) value.toInt().toString() else String.format(Locale.US, "%.1f", value)

private fun formatTempInputValue(valueF: Double, unit: TemperatureUnit): String {
    val value = unit.fromFahrenheit(valueF)
    return if (value % 1.0 == 0.0) value.toInt().toString() else String.format(Locale.US, "%.1f", value)
}

@Composable
private fun RoastEditContent(
    beanName: String,
    onBeanNameChange: (String) -> Unit,
    roastLevel: String,
    onRoastLevelChange: (String) -> Unit,
    duration: String,
    onDurationChange: (String) -> Unit,
    preBatchWeight: String,
    onPreBatchWeightChange: (String) -> Unit,
    postBatchWeight: String,
    onPostBatchWeightChange: (String) -> Unit,
    chargeTemp: String,
    onChargeTempChange: (String) -> Unit,
    targetTemp: String,
    onTargetTempChange: (String) -> Unit,
    targetTime: String,
    onTargetTimeChange: (String) -> Unit,
    targetCurveExponent: Double,
    onTargetCurveExponentChange: (Double) -> Unit,
    notes: String,
    onNotesChange: (String) -> Unit,
    readings: List<EditableReading>,
    deletedReadingIds: Set<Long>,
    onReadingsChange: (List<EditableReading>) -> Unit,
    onDeletedReadingIdsChange: (Set<Long>) -> Unit,
    temperatureUnit: TemperatureUnit,
    modifier: Modifier = Modifier
) {
    val visibleReadings = readings.filterNot { it.id in deletedReadingIds }
    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        contentPadding = PaddingValues(vertical = 8.dp)
    ) {
        item {
            OutlinedTextField(
                value = beanName,
                onValueChange = onBeanNameChange,
                label = { Text("Bean Name") },
                modifier = Modifier.fillMaxWidth(),
                singleLine = true
            )
        }
        item {
            Text("Roast Level", style = MaterialTheme.typography.labelLarge)
            Text(
                roastLevel,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.primary
            )
            val selectedIndex = DETAIL_ROAST_LEVELS.indexOf(roastLevel).takeIf { it >= 0 } ?: 2
            Slider(
                value = selectedIndex.toFloat(),
                onValueChange = { v ->
                    onRoastLevelChange(DETAIL_ROAST_LEVELS[v.roundToInt().coerceIn(DETAIL_ROAST_LEVELS.indices)])
                },
                valueRange = 0f..DETAIL_ROAST_LEVELS.lastIndex.toFloat(),
                steps = DETAIL_ROAST_LEVELS.size - 2,
                modifier = Modifier.fillMaxWidth()
            )
        }
        item {
            OutlinedTextField(
                value = duration,
                onValueChange = onDurationChange,
                label = { Text("Total Duration") },
                placeholder = { Text("MM:SS") },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Text),
                modifier = Modifier.fillMaxWidth(),
                singleLine = true
            )
        }
        item {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = preBatchWeight,
                    onValueChange = onPreBatchWeightChange,
                    label = { Text("Pre-Batch Weight") },
                    suffix = { Text("g") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    modifier = Modifier.weight(1f),
                    singleLine = true
                )
                OutlinedTextField(
                    value = postBatchWeight,
                    onValueChange = onPostBatchWeightChange,
                    label = { Text("Post-Batch Weight") },
                    suffix = { Text("g") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    modifier = Modifier.weight(1f),
                    singleLine = true
                )
            }
        }
        item {
            OutlinedTextField(
                value = chargeTemp,
                onValueChange = onChargeTempChange,
                label = { Text("Charge Temp") },
                suffix = { Text(temperatureUnit.symbol) },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                modifier = Modifier.fillMaxWidth(),
                singleLine = true
            )
        }
        item {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = targetTemp,
                    onValueChange = onTargetTempChange,
                    label = { Text("Target Drop Temp") },
                    suffix = { Text(temperatureUnit.symbol) },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    modifier = Modifier.weight(1f),
                    singleLine = true
                )
                OutlinedTextField(
                    value = targetTime,
                    onValueChange = onTargetTimeChange,
                    label = { Text("Target Time") },
                    placeholder = { Text("MM:SS") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Text),
                    modifier = Modifier.weight(1f),
                    singleLine = true
                )
            }
        }
        item {
            TargetCurveSelector(
                exponent = targetCurveExponent,
                onExponentChange = onTargetCurveExponentChange,
                modifier = Modifier.fillMaxWidth()
            )
        }
        item {
            OutlinedTextField(
                value = notes,
                onValueChange = onNotesChange,
                label = { Text("Notes") },
                modifier = Modifier.fillMaxWidth(),
                minLines = 3,
                maxLines = 6
            )
        }

        if (visibleReadings.isNotEmpty()) {
            item {
                Text(
                    "Temperature Readings",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold
                )
            }
            items(visibleReadings, key = { it.id }) { draft ->
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)
                ) {
                    Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            OutlinedTextField(
                                value = draft.timestampInput,
                                onValueChange = { newValue ->
                                    onReadingsChange(readings.map {
                                        if (it.id == draft.id) it.copy(timestampInput = newValue) else it
                                    })
                                },
                                label = { Text("Time") },
                                placeholder = { Text("MM:SS") },
                                modifier = Modifier.weight(1f),
                                singleLine = true
                            )
                            OutlinedTextField(
                                value = draft.tempInput,
                                onValueChange = { newValue ->
                                    onReadingsChange(readings.map {
                                        if (it.id == draft.id) it.copy(tempInput = newValue) else it
                                    })
                                },
                                label = { Text("Temp") },
                                suffix = { Text(temperatureUnit.symbol) },
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                modifier = Modifier.weight(1f),
                                singleLine = true
                            )
                            IconButton(onClick = { onDeletedReadingIdsChange(deletedReadingIds + draft.id) }) {
                                Icon(
                                    Icons.Default.Delete,
                                    contentDescription = "Delete reading",
                                    tint = MaterialTheme.colorScheme.error
                                )
                            }
                        }
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Checkbox(
                                checked = draft.isFirstCrack,
                                onCheckedChange = { checked ->
                                    onReadingsChange(readings.map {
                                        when (it.id) {
                                            draft.id -> it.copy(isFirstCrack = checked)
                                            else -> if (checked) it.copy(isFirstCrack = false) else it
                                        }
                                    })
                                }
                            )
                            Text("First Crack", style = MaterialTheme.typography.bodyMedium)
                        }
                    }
                }
            }
        }

        item { Spacer(Modifier.height(16.dp)) }
    }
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
