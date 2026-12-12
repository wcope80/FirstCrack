package com.example.firstcrack.ui.roast

import android.media.AudioManager
import android.media.ToneGenerator
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.RestartAlt
import androidx.compose.material.icons.filled.Save
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Thermostat
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.firstcrack.R
import com.example.firstcrack.data.AppPreferences
import com.example.firstcrack.data.RoastRepository
import com.example.firstcrack.data.TemperatureUnit
import com.example.firstcrack.domain.roast.RoastLevels
import com.example.firstcrack.domain.roast.RoastPlan
import com.example.firstcrack.domain.roast.parseTargetDurationSeconds
import com.example.firstcrack.ui.components.TargetCurveSelector
import com.example.firstcrack.ui.components.TargetPlanPreview
import com.example.firstcrack.ui.components.formatTargetCurveExponent
import com.example.firstcrack.ui.components.targetCurveExponentLabel
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ActiveRoastScreen(
    repository: RoastRepository,
    countdownBeepsEnabled: Boolean,
    temperatureUnit: TemperatureUnit,
    planTolerancePercent: Float,
    rorToleranceFraction: Double,
    rorToleranceFloorFPerMin: Double,
    onRoastSaved: (Long) -> Unit,
    onViewHistory: () -> Unit,
    onOpenSettings: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: ActiveRoastViewModel = viewModel { ActiveRoastViewModel(repository, rorToleranceFraction, rorToleranceFloorFPerMin) }
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val sessions by repository.getAllSessions().collectAsStateWithLifecycle(initialValue = emptyList())
    val beanSuggestions = remember(sessions) {
        sessions.map { it.beanName.trim() }
            .filter { it.isNotEmpty() }
            .distinctBy { it.lowercase() }
            .sortedBy { it.lowercase() }
    }
    val snackbarHostState = remember { SnackbarHostState() }
    var showFinishDialog by remember { mutableStateOf(false) }
    var finalTempInput by remember { mutableStateOf("") }
    var markFinishAsFirstCrack by remember { mutableStateOf(false) }
    val unit = uiState.temperatureUnit

    LaunchedEffect(temperatureUnit) {
        viewModel.setTemperatureUnit(temperatureUnit)
    }

    LaunchedEffect(planTolerancePercent) {
        viewModel.setPlanTolerancePercent(planTolerancePercent)
    }

    val view = LocalView.current
    DisposableEffect(uiState.isRunning) {
        view.keepScreenOn = uiState.isRunning
        onDispose { view.keepScreenOn = false }
    }

    val context = LocalContext.current
    val toneGenerator = remember {
        runCatching { ToneGenerator(AudioManager.STREAM_ALARM, 100) }.getOrNull()
    }
    DisposableEffect(toneGenerator) {
        onDispose { toneGenerator?.release() }
    }
    LaunchedEffect(uiState.elapsedSeconds, uiState.isRunning, countdownBeepsEnabled) {
        if (!countdownBeepsEnabled || !uiState.isRunning) return@LaunchedEffect
        val sec = uiState.elapsedSeconds
        if (sec <= 0) return@LaunchedEffect
        val mod = sec % 60
        when {
            mod in 55..59 -> toneGenerator?.startTone(ToneGenerator.TONE_PROP_BEEP, 150)
            mod == 0 -> toneGenerator?.startTone(ToneGenerator.TONE_PROP_ACK, 1200)
        }
    }

    LaunchedEffect(uiState.savedSessionId) {
        uiState.savedSessionId?.let { sessionId ->
            onRoastSaved(sessionId)
            viewModel.resetRoast()
        }
    }

    LaunchedEffect(uiState.errorMessage) {
        uiState.errorMessage?.let { message ->
            snackbarHostState.showSnackbar(message)
            viewModel.clearError()
        }
    }

    Scaffold(
        modifier = modifier,
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            CenterAlignedTopAppBar(
                title = {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Icon(
                                painter = painterResource(R.drawable.ic_launcher_foreground),
                                contentDescription = null,
                                tint = Color.Unspecified,
                                modifier = Modifier.size(28.dp)
                            )
                            Text("First Crack", fontWeight = FontWeight.Bold)
                        }
                        StageStatusLine(
                            stage = uiState.stage,
                            elapsedSeconds = uiState.elapsedSeconds,
                            isRunning = uiState.isRunning
                        )
                    }
                },
                navigationIcon = {
                    IconButton(onClick = onViewHistory) {
                        Icon(Icons.AutoMirrored.Filled.List, contentDescription = "History")
                    }
                },
                actions = {
                    IconButton(onClick = onOpenSettings) {
                        Icon(Icons.Default.Settings, contentDescription = "Settings")
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.surface
                )
            )
        },
        bottomBar = {
            when (uiState.stage) {
                RoastStage.FINISHING -> SaveRoastBar(
                    isSaving = uiState.isSaving,
                    onSave = viewModel::saveRoast
                )
                RoastStage.SETUP, RoastStage.ROASTING -> Unit
            }
        }
    ) { innerPadding ->
        when (uiState.stage) {
            RoastStage.SETUP -> SetupContent(
                uiState = uiState,
                unit = unit,
                beanSuggestions = beanSuggestions,
                onBeanNameChange = viewModel::updateBeanName,
                onPreBatchWeightChange = viewModel::updatePreBatchWeight,
                onChargeTempChange = viewModel::updateChargeTemp,
                onTargetTempChange = viewModel::updateTargetTemp,
                onTargetTimeChange = viewModel::updateTargetTime,
                onTargetCurveExponentChange = viewModel::updateTargetCurveExponent,
                onStart = viewModel::startTimer,
                modifier = Modifier.padding(innerPadding)
            )

            RoastStage.ROASTING -> RoastingContent(
                uiState = uiState,
                unit = unit,
                beanSuggestions = beanSuggestions,
                onBeanNameChange = viewModel::updateBeanName,
                onTurningPointTempChange = viewModel::updateTurningPointTemp,
                onMarkTurningPoint = viewModel::markTurningPoint,
                onTempInputChange = viewModel::updateTempInput,
                onMarkNextAsFcChange = viewModel::updateMarkNextReadingAsFirstCrack,
                onRecordTemp = viewModel::recordTemperature,
                onFinish = {
                    viewModel.pauseTimer()
                    markFinishAsFirstCrack = uiState.markNextReadingAsFirstCrack && !uiState.hasFirstCrack
                    showFinishDialog = true
                },
                onReset = viewModel::resetRoast,
                modifier = Modifier.padding(innerPadding)
            )

            RoastStage.FINISHING -> FinishingContent(
                uiState = uiState,
                unit = unit,
                onBeanNameChange = viewModel::updateBeanName,
                onPreBatchWeightChange = viewModel::updatePreBatchWeight,
                onPostBatchWeightChange = viewModel::updatePostBatchWeight,
                onNotesChange = viewModel::updateNotes,
                onRoastLevelChange = viewModel::updateRoastLevel,
                onBackToRoasting = viewModel::backToRoasting,
                modifier = Modifier.padding(innerPadding)
            )
        }
    }

    if (showFinishDialog) {
        val canMarkFinishFc = !uiState.hasFirstCrack
        AlertDialog(
            onDismissRequest = {
                showFinishDialog = false
                if (uiState.stage == RoastStage.ROASTING) viewModel.startTimer()
            },
            title = { Text("Finish Roast") },
            text = {
                Column {
                    Text("Enter the final temperature before cooling.")
                    Spacer(Modifier.height(8.dp))
                    OutlinedTextField(
                        value = finalTempInput,
                        onValueChange = { finalTempInput = it },
                        label = { Text("Final Temp (${unit.symbol})") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        singleLine = true
                    )
                    if (canMarkFinishFc) {
                        Spacer(Modifier.height(8.dp))
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Checkbox(
                                checked = markFinishAsFirstCrack,
                                onCheckedChange = { markFinishAsFirstCrack = it }
                            )
                            Text("First Crack")
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        if (canMarkFinishFc) {
                            viewModel.updateMarkNextReadingAsFirstCrack(markFinishAsFirstCrack)
                        }
                        viewModel.finishRoast(finalTempInput)
                        if (finalTempInput.toDoubleOrNull() != null) {
                            finalTempInput = ""
                            markFinishAsFirstCrack = false
                            showFinishDialog = false
                        }
                    }
                ) { Text("Finish") }
            },
            dismissButton = {
                TextButton(onClick = {
                    showFinishDialog = false
                    if (uiState.stage == RoastStage.ROASTING) viewModel.startTimer()
                }) { Text("Cancel") }
            }
        )
    }
}

@Composable
private fun SetupContent(
    uiState: ActiveRoastUiState,
    unit: TemperatureUnit,
    beanSuggestions: List<String>,
    onBeanNameChange: (String) -> Unit,
    onPreBatchWeightChange: (String) -> Unit,
    onChargeTempChange: (String) -> Unit,
    onTargetTempChange: (String) -> Unit,
    onTargetTimeChange: (String) -> Unit,
    onTargetCurveExponentChange: (Double) -> Unit,
    onStart: () -> Unit,
    modifier: Modifier = Modifier
) {
    val listState = rememberLazyListState()
    LaunchedEffect(Unit) { listState.scrollToItem(0) }
    val previewPlan = remember(
        uiState.chargeTempInput,
        uiState.targetTempInput,
        uiState.targetTimeInput,
        uiState.targetCurveExponent,
        unit
    ) {
        val chargeTempF = uiState.chargeTempInput.toDoubleOrNull()?.let(unit::toFahrenheit)
        val targetTempF = uiState.targetTempInput.toDoubleOrNull()?.let(unit::toFahrenheit)
        val targetTimeSec = parseTargetDurationSeconds(uiState.targetTimeInput)
        RoastPlan.buildProvisional(
            chargeTempF = chargeTempF,
            targetTimeSec = targetTimeSec,
            targetTempF = targetTempF,
            curveExponent = uiState.targetCurveExponent
        )
    }
    LazyColumn(
        state = listState,
        modifier = modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        contentPadding = PaddingValues(vertical = 8.dp)
    ) {
        item {
            BeanNameField(
                value = uiState.beanName,
                onValueChange = onBeanNameChange,
                suggestions = beanSuggestions,
                modifier = Modifier.fillMaxWidth()
            )
        }
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                WeightInput(
                    value = uiState.preBatchWeightInput,
                    onValueChange = onPreBatchWeightChange,
                    label = "Batch Weight",
                    modifier = Modifier.weight(1f)
                )
                OutlinedTextField(
                    value = uiState.chargeTempInput,
                    onValueChange = onChargeTempChange,
                    label = { Text("Charge Temp") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    modifier = Modifier.weight(1f),
                    singleLine = true,
                    suffix = { Text(unit.symbol) }
                )
            }
        }
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedTextField(
                    value = uiState.targetTempInput,
                    onValueChange = onTargetTempChange,
                    label = { Text("Target Temp") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    modifier = Modifier.weight(1f),
                    singleLine = true,
                    suffix = { Text(unit.symbol) }
                )
                OutlinedTextField(
                    value = uiState.targetTimeInput,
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
                exponent = uiState.targetCurveExponent,
                onExponentChange = onTargetCurveExponentChange,
                modifier = Modifier.fillMaxWidth()
            )
        }
        previewPlan?.let { plan ->
            item {
                TargetPlanPreview(
                    plan = plan,
                    unit = unit,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }
        item {
            TimerDisplay(
                elapsedSeconds = uiState.elapsedSeconds,
                isRunning = uiState.isRunning
            )
        }
        item {
            TimerControls(
                stage = uiState.stage,
                hasStarted = uiState.elapsedSeconds > 0,
                canFinish = false,
                onStart = onStart,
                onFinish = {},
                onReset = {}
            )
        }
        item { Spacer(Modifier.height(16.dp)) }
    }
}

@Composable
private fun RoastingContent(
    uiState: ActiveRoastUiState,
    unit: TemperatureUnit,
    beanSuggestions: List<String>,
    onBeanNameChange: (String) -> Unit,
    onTurningPointTempChange: (String) -> Unit,
    onMarkTurningPoint: () -> Unit,
    onTempInputChange: (String) -> Unit,
    onMarkNextAsFcChange: (Boolean) -> Unit,
    onRecordTemp: () -> Unit,
    onFinish: () -> Unit,
    onReset: () -> Unit,
    modifier: Modifier = Modifier
) {
    val logListState = rememberLazyListState()
    val hasTurningPoint = uiState.recordings.isNotEmpty()
    val canRecord = hasTurningPoint && uiState.currentTempInput.toDoubleOrNull() != null

    Column(
        modifier = modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp)
    ) {
        // Pinned capture area
        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            CompactTimerHeader(
                elapsedSeconds = uiState.elapsedSeconds,
                isRunning = uiState.isRunning
            )
            BeanNameField(
                value = uiState.beanName,
                onValueChange = onBeanNameChange,
                suggestions = beanSuggestions,
                modifier = Modifier.fillMaxWidth()
            )
            TimerControls(
                stage = uiState.stage,
                hasStarted = uiState.elapsedSeconds > 0,
                canFinish = uiState.recordings.isNotEmpty(),
                onStart = {},
                onFinish = onFinish,
                onReset = onReset
            )

            if (!hasTurningPoint) {
                TurningPointCard(
                    turningPoint = null,
                    tempInput = uiState.turningPointTempInput,
                    onTempChange = onTurningPointTempChange,
                    canMark = uiState.elapsedSeconds > 0 &&
                        uiState.turningPointTempInput.toDoubleOrNull() != null,
                    onMark = onMarkTurningPoint,
                    unit = unit
                )
            } else {
                TemperatureInput(
                    tempValue = uiState.currentTempInput,
                    onTempChange = onTempInputChange,
                    onRecord = onRecordTemp,
                    enabled = true,
                    unit = unit
                )
                if (!uiState.hasFirstCrack) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Checkbox(
                            checked = uiState.markNextReadingAsFirstCrack,
                            onCheckedChange = onMarkNextAsFcChange,
                            enabled = canRecord
                        )
                        Text(
                            text = "First Crack",
                            style = MaterialTheme.typography.bodyMedium
                        )
                    }
                }
                uiState.roastFeedback?.let { feedback ->
                    RoastFeedbackCard(feedback = feedback, unit = unit)
                }
            }
        }

        Spacer(Modifier.height(8.dp))

        // Scrolling log (newest-first)
        LazyColumn(
            state = logListState,
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f),
            verticalArrangement = Arrangement.spacedBy(8.dp),
            contentPadding = PaddingValues(bottom = 16.dp)
        ) {
            val chargeTemp = uiState.chargeTempInput.toDoubleOrNull()
            if (uiState.recordings.isNotEmpty() || chargeTemp != null) {
                item {
                    Text(
                        "Temperature Log",
                        style = MaterialTheme.typography.titleMedium,
                        modifier = Modifier.padding(top = 4.dp)
                    )
                }

                val logReadings = uiState.recordings.asReversed()
                items(logReadings, key = { "${it.timestampSeconds}-${it.isFirstCrack}-${it.temperatureF}" }) { entry ->
                    TemperatureEntryCard(entry = entry, unit = unit)
                }

                if (chargeTemp != null) {
                    item {
                        TemperatureEntryCard(
                            timeLabel = "Charge",
                            temperatureF = unit.toFahrenheit(chargeTemp),
                            unit = unit
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun FinishingContent(
    uiState: ActiveRoastUiState,
    unit: TemperatureUnit,
    onBeanNameChange: (String) -> Unit,
    onPreBatchWeightChange: (String) -> Unit,
    onPostBatchWeightChange: (String) -> Unit,
    onNotesChange: (String) -> Unit,
    onRoastLevelChange: (String) -> Unit,
    onBackToRoasting: () -> Unit,
    modifier: Modifier = Modifier
) {
    val listState = rememberLazyListState()
    LaunchedEffect(Unit) { listState.scrollToItem(0) }
    LazyColumn(
        state = listState,
        modifier = modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        contentPadding = PaddingValues(vertical = 8.dp)
    ) {
        item {
            BeanNameField(
                value = uiState.beanName,
                onValueChange = onBeanNameChange,
                suggestions = emptyList(),
                modifier = Modifier.fillMaxWidth()
            )
        }
        item {
            FinishSummaryCard(
                beanName = uiState.beanName,
                durationSeconds = uiState.elapsedSeconds,
                chargeTempInput = uiState.chargeTempInput,
                preBatchWeightInput = uiState.preBatchWeightInput,
                postBatchWeightInput = uiState.postBatchWeightInput,
                turningPoint = uiState.recordings.firstOrNull(),
                firstCrack = uiState.firstCrackEntry,
                readingCount = uiState.recordings.size,
                targetTempInput = uiState.targetTempInput,
                targetTimeInput = uiState.targetTimeInput,
                targetCurveExponent = uiState.targetCurveExponent,
                unit = unit
            )
        }
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                WeightInput(
                    value = uiState.preBatchWeightInput,
                    onValueChange = onPreBatchWeightChange,
                    label = "Pre-Batch",
                    modifier = Modifier.weight(1f)
                )
                WeightInput(
                    value = uiState.postBatchWeightInput,
                    onValueChange = onPostBatchWeightChange,
                    label = "Post-Batch",
                    modifier = Modifier.weight(1f)
                )
            }
        }
        item {
            OutlinedTextField(
                value = uiState.notes,
                onValueChange = onNotesChange,
                label = { Text("Notes") },
                placeholder = { Text("First crack at 7:30, etc.") },
                modifier = Modifier.fillMaxWidth(),
                minLines = 2,
                maxLines = 4
            )
        }
        item {
            RoastLevelSelector(
                selected = uiState.roastLevel,
                onSelect = onRoastLevelChange
            )
        }
        item {
            TextButton(
                onClick = onBackToRoasting,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text("Back to Roasting")
            }
        }
        item { Spacer(Modifier.height(16.dp)) }
    }
}

private fun stageLabel(stage: RoastStage): String = when (stage) {
    RoastStage.SETUP -> "Setup"
    RoastStage.ROASTING -> "Roasting"
    RoastStage.FINISHING -> "Cooling & Finish"
}

@Composable
private fun StageStatusLine(
    stage: RoastStage,
    elapsedSeconds: Int,
    isRunning: Boolean
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        if (stage != RoastStage.SETUP) {
            Text(
                text = formatSeconds(elapsedSeconds),
                style = MaterialTheme.typography.titleSmall,
                fontFamily = FontFamily.Monospace,
                fontWeight = FontWeight.Bold,
                color = if (isRunning) MaterialTheme.colorScheme.primary
                else MaterialTheme.colorScheme.onSurfaceVariant
            )
            Text(
                text = "·",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Text(
            text = stageLabel(stage),
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun BeanNameField(
    value: String,
    onValueChange: (String) -> Unit,
    suggestions: List<String>,
    modifier: Modifier = Modifier
) {
    var expanded by remember { mutableStateOf(false) }
    val filtered = remember(value, suggestions) {
        val trimmed = value.trim()
        if (trimmed.isEmpty()) suggestions
        else suggestions.filter { it.contains(trimmed, ignoreCase = true) }
    }
    val showMenu = expanded && filtered.isNotEmpty()

    ExposedDropdownMenuBox(
        expanded = showMenu,
        onExpandedChange = { expanded = it },
        modifier = modifier
    ) {
        OutlinedTextField(
            value = value,
            onValueChange = {
                onValueChange(it)
                expanded = true
            },
            label = { Text("Coffee Bean") },
            placeholder = { Text("e.g. Ethiopian Yirgacheffe") },
            modifier = Modifier
                .fillMaxWidth()
                .menuAnchor(MenuAnchorType.PrimaryEditable),
            singleLine = true,
            trailingIcon = {
                if (suggestions.isNotEmpty()) {
                    ExposedDropdownMenuDefaults.TrailingIcon(expanded = showMenu)
                }
            }
        )
        ExposedDropdownMenu(
            expanded = showMenu,
            onDismissRequest = { expanded = false }
        ) {
            filtered.forEach { name ->
                DropdownMenuItem(
                    text = { Text(name) },
                    onClick = {
                        onValueChange(name)
                        expanded = false
                    },
                    contentPadding = ExposedDropdownMenuDefaults.ItemContentPadding
                )
            }
        }
    }
}

@Composable
private fun SaveRoastBar(isSaving: Boolean, onSave: () -> Unit) {
    BottomAppBar(
        containerColor = MaterialTheme.colorScheme.surface,
        tonalElevation = 3.dp
    ) {
        Button(
            onClick = onSave,
            enabled = !isSaving,
            modifier = Modifier.fillMaxWidth(),
            colors = ButtonDefaults.buttonColors(
                containerColor = MaterialTheme.colorScheme.primary
            )
        ) {
            if (isSaving) {
                CircularProgressIndicator(
                    modifier = Modifier.size(20.dp),
                    color = MaterialTheme.colorScheme.onPrimary,
                    strokeWidth = 2.dp
                )
            } else {
                Icon(Icons.Default.Save, contentDescription = null, modifier = Modifier.size(20.dp))
                Spacer(Modifier.width(8.dp))
                Text("Save Roast")
            }
        }
    }
}

@Composable
private fun TurningPointCard(
    turningPoint: TempEntry?,
    tempInput: String,
    onTempChange: (String) -> Unit,
    canMark: Boolean,
    onMark: () -> Unit,
    unit: TemperatureUnit
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceVariant
        ),
        border = BorderStroke(
            1.dp,
            MaterialTheme.colorScheme.tertiary.copy(alpha = 0.45f)
        )
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    Icons.Default.Thermostat,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.tertiary
                )
                Spacer(Modifier.width(10.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        "Turning Point",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold
                    )
                    if (turningPoint == null) {
                        Text(
                            "Enter the low temp after charge, then mark it.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    } else {
                        Text(
                            "Marked at ${formatSeconds(turningPoint.timestampSeconds)}",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.tertiary,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
                if (turningPoint != null) {
                    Text(
                        formatTemp(turningPoint.temperatureF, unit),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
            }
            if (turningPoint == null) {
                Spacer(Modifier.height(10.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    OutlinedTextField(
                        value = tempInput,
                        onValueChange = onTempChange,
                        label = { Text("Temp (${unit.symbol})") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        modifier = Modifier.weight(1f),
                        singleLine = true
                    )
                    Button(onClick = onMark, enabled = canMark) {
                        Text("Mark")
                    }
                }
            }
        }
    }
}

@Composable
private fun FinishSummaryCard(
    beanName: String,
    durationSeconds: Int,
    chargeTempInput: String,
    preBatchWeightInput: String,
    postBatchWeightInput: String,
    turningPoint: TempEntry?,
    firstCrack: TempEntry?,
    readingCount: Int,
    targetTempInput: String,
    targetTimeInput: String,
    targetCurveExponent: Double,
    unit: TemperatureUnit
) {
    val preWeight = preBatchWeightInput.toDoubleOrNull()
    val postWeight = postBatchWeightInput.toDoubleOrNull()
    val weightLossText = if (preWeight != null && postWeight != null && preWeight > 0.0) {
        val loss = preWeight - postWeight
        String.format(Locale.US, "%.1f g (%.1f%%)", loss, loss / preWeight * 100.0)
    } else null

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
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    Icons.Default.CheckCircle,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.tertiary
                )
                Spacer(Modifier.width(10.dp))
                Column {
                    Text(
                        "Roast Complete",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        "Add batch weights, notes, and a roast level, then save.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            Spacer(Modifier.height(12.dp))

            SummaryRow("Bean", beanName.ifBlank { "—" })
            SummaryRow("Duration", formatSeconds(durationSeconds))
            SummaryRow("Charge Temp", formatTempInput(chargeTempInput, unit))
            if (targetTimeInput.isNotBlank()) SummaryRow("Target Time", targetTimeInput)
            if (targetTempInput.isNotBlank()) SummaryRow("Target Drop Temp", formatTempInput(targetTempInput, unit))
            if (targetTimeInput.isNotBlank() || targetTempInput.isNotBlank()) {
                SummaryRow(
                    "Curve Aggressiveness",
                    "${targetCurveExponentLabel(targetCurveExponent)} " +
                        "(${formatTargetCurveExponent(targetCurveExponent)})"
                )
            }
            SummaryRow("Pre-Batch", formatWeightInput(preBatchWeightInput))
            SummaryRow("Post-Batch", formatWeightInput(postBatchWeightInput))
            weightLossText?.let { SummaryRow("Weight Loss", it) }
            SummaryRow(
                "Turning Point",
                turningPoint?.let {
                    "${formatSeconds(it.timestampSeconds)}  •  ${formatTemp(it.temperatureF, unit)}"
                } ?: "—"
            )
            SummaryRow(
                "First Crack",
                firstCrack?.let {
                    "${formatSeconds(it.timestampSeconds)}  •  ${formatTemp(it.temperatureF, unit)}"
                } ?: "—"
            )
            firstCrack?.let { crack ->
                val devSeconds = (durationSeconds - crack.timestampSeconds).coerceAtLeast(0)
                val pct = if (durationSeconds > 0) devSeconds * 100.0 / durationSeconds else 0.0
                SummaryRow(
                    "Development Time",
                    "${formatSeconds(devSeconds)} (${String.format(Locale.US, "%.1f%%", pct)})"
                )
            }
            SummaryRow("Readings", "$readingCount temperature points")
        }
    }
}

@Composable
private fun SummaryRow(label: String, value: String) {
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

private fun formatSeconds(totalSeconds: Int): String {
    val minutes = totalSeconds / 60
    val seconds = totalSeconds % 60
    return String.format("%02d:%02d", minutes, seconds)
}

private fun formatTemp(valueF: Double, unit: TemperatureUnit): String = unit.format(valueF)

private fun formatTempInput(input: String, unit: TemperatureUnit): String = unit.formatInput(input)

private fun formatWeightInput(input: String): String =
    input.toDoubleOrNull()?.let { String.format(Locale.US, "%.1f g", it) } ?: "—"

@Composable
private fun WeightInput(
    value: String,
    onValueChange: (String) -> Unit,
    label: String,
    modifier: Modifier = Modifier
) {
    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        label = { Text(label) },
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
        modifier = modifier,
        singleLine = true,
        suffix = { Text("g") }
    )
}

@Composable
private fun CompactTimerHeader(elapsedSeconds: Int, isRunning: Boolean) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        color = MaterialTheme.colorScheme.surface,
        tonalElevation = 2.dp,
        shadowElevation = 2.dp
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 10.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(
                text = "ROAST TIMER",
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Text(
                text = formatSeconds(elapsedSeconds),
                fontSize = 72.sp,
                fontWeight = FontWeight.Bold,
                fontFamily = FontFamily.Monospace,
                color = if (isRunning) MaterialTheme.colorScheme.primary
                else MaterialTheme.colorScheme.onSurface
            )
        }
    }
}

@Composable
private fun TimerDisplay(elapsedSeconds: Int, isRunning: Boolean) {
    val minutes = elapsedSeconds / 60
    val seconds = elapsedSeconds % 60

    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceVariant
        )
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(
                text = "ROAST TIMER",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(Modifier.height(8.dp))
            Text(
                text = String.format("%02d:%02d", minutes, seconds),
                fontSize = 64.sp,
                fontWeight = FontWeight.Bold,
                fontFamily = FontFamily.Monospace,
                color = if (isRunning) MaterialTheme.colorScheme.primary
                else MaterialTheme.colorScheme.onSurface
            )
        }
    }
}

@Composable
private fun TimerControls(
    stage: RoastStage,
    hasStarted: Boolean,
    canFinish: Boolean,
    onStart: () -> Unit,
    onFinish: () -> Unit,
    onReset: () -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (stage == RoastStage.SETUP) {
            FilledTonalButton(
                onClick = onStart,
                modifier = Modifier.fillMaxWidth()
            ) {
                Icon(Icons.Default.PlayArrow, contentDescription = null, modifier = Modifier.size(20.dp))
                Spacer(Modifier.width(6.dp))
                Text("Start Roast")
            }
        } else {
            FilledTonalButton(
                onClick = onFinish,
                enabled = canFinish,
                modifier = Modifier.weight(1f),
                colors = ButtonDefaults.filledTonalButtonColors(
                    containerColor = MaterialTheme.colorScheme.tertiary,
                    contentColor = MaterialTheme.colorScheme.onTertiary
                )
            ) {
                Icon(Icons.Default.Check, contentDescription = null, modifier = Modifier.size(20.dp))
                Spacer(Modifier.width(6.dp))
                Text("Finish")
            }
            if (hasStarted) {
                FilledTonalIconButton(onClick = onReset) {
                    Icon(Icons.Default.RestartAlt, contentDescription = "Reset roast")
                }
            }
        }
    }
}

@Composable
private fun RoastLevelSelector(selected: String, onSelect: (String) -> Unit) {
    val selectedLevel = RoastLevels.normalize(selected)
    val selectedIndex = RoastLevels.indexOf(selectedLevel)
    Column {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text("Roast Level", style = MaterialTheme.typography.labelMedium)
            Text(
                selectedLevel,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.primary
            )
        }
        Slider(
            value = selectedIndex.toFloat(),
            onValueChange = { value ->
                onSelect(RoastLevels.ALL[value.roundToInt().coerceIn(RoastLevels.ALL.indices)])
            },
            valueRange = 0f..RoastLevels.ALL.lastIndex.toFloat(),
            steps = RoastLevels.ALL.size - 2,
            modifier = Modifier.fillMaxWidth()
        )
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                RoastLevels.ALL.first(),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Text(
                RoastLevels.ALL.last(),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
private fun TemperatureInput(
    tempValue: String,
    onTempChange: (String) -> Unit,
    onRecord: () -> Unit,
    enabled: Boolean,
    unit: TemperatureUnit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Text(
            text = "Record Temp:",
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.SemiBold
        )
        OutlinedTextField(
            value = tempValue,
            onValueChange = onTempChange,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
            modifier = Modifier.weight(1f),
            singleLine = true,
            enabled = enabled,
            placeholder = { Text(unit.symbol) },
            suffix = { Text(unit.symbol) }
        )
        FilledIconButton(
            onClick = onRecord,
            enabled = enabled && tempValue.isNotBlank() && tempValue.toDoubleOrNull() != null,
            colors = IconButtonDefaults.filledIconButtonColors(
                containerColor = MaterialTheme.colorScheme.tertiary,
                contentColor = MaterialTheme.colorScheme.onTertiary
            )
        ) {
            Icon(Icons.Default.Add, contentDescription = "Record temperature")
        }
    }
}

@Composable
private fun TemperatureEntryCard(entry: TempEntry, unit: TemperatureUnit) {
    TemperatureEntryCard(
        timeLabel = formatSeconds(entry.timestampSeconds),
        temperatureF = entry.temperatureF,
        unit = unit,
        label = if (entry.isFirstCrack) "First Crack" else null
    )
}

@Composable
private fun RoastFeedbackCard(feedback: RoastFeedbackUi, unit: TemperatureUnit) {
    val status = feedback.status
    val headline = when (status) {
        RoastPlan.PlanStatus.ON_PLAN -> "On plan"
        RoastPlan.PlanStatus.CATCHING_UP -> "Catching up"
        RoastPlan.PlanStatus.COOLING_BACK -> "Cooling back"
        RoastPlan.PlanStatus.HOLDING_BELOW -> "Holding below plan"
        RoastPlan.PlanStatus.HOLDING_ABOVE -> "Holding above plan"
        RoastPlan.PlanStatus.FALLING_BEHIND -> "Falling behind"
        RoastPlan.PlanStatus.RUNNING_HOT -> "Running hot"
        RoastPlan.PlanStatus.ROR_HIGH -> "ROR high"
        RoastPlan.PlanStatus.ROR_LOW -> "ROR low"
        RoastPlan.PlanStatus.INSUFFICIENT_DATA -> "At turning point"
    }
    val statusColor = when (status) {
        RoastPlan.PlanStatus.ON_PLAN -> MaterialTheme.colorScheme.tertiary
        RoastPlan.PlanStatus.CATCHING_UP,
        RoastPlan.PlanStatus.COOLING_BACK,
        RoastPlan.PlanStatus.ROR_LOW -> MaterialTheme.colorScheme.primary
        RoastPlan.PlanStatus.FALLING_BEHIND,
        RoastPlan.PlanStatus.RUNNING_HOT,
        RoastPlan.PlanStatus.ROR_HIGH -> MaterialTheme.colorScheme.error
        else -> MaterialTheme.colorScheme.onSurfaceVariant
    }

    fun convertRor(rorFPerMin: Double?): Double? = rorFPerMin?.let {
        if (unit == TemperatureUnit.CELSIUS) it / 1.8 else it
    }

    fun formatRor(rorFPerMin: Double?): String {
        val value = convertRor(rorFPerMin) ?: return "—"
        return String.format(Locale.US, "%.1f%s/min", value, unit.symbol)
    }

    fun formatRorDelta(rorDeltaFPerMin: Double?): String {
        val value = convertRor(rorDeltaFPerMin) ?: return "—"
        return String.format(Locale.US, "%+.1f%s/min", value, unit.symbol)
    }

    val deltaDisplay = unit.fromFahrenheit(abs(feedback.tempDeltaF))
    val tempText = when {
        abs(feedback.tempDeltaF) < 0.05 -> "Temp: on plan"
        feedback.tempDeltaF > 0 ->
            String.format(Locale.US, "Temp: %.1f%s above plan", deltaDisplay, unit.symbol)
        else ->
            String.format(Locale.US, "Temp: %.1f%s below plan", deltaDisplay, unit.symbol)
    }

    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceVariant
        )
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Text(
                text = "Plan Tracking",
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold
            )
            Text(
                text = headline,
                style = MaterialTheme.typography.bodyLarge,
                fontWeight = FontWeight.Bold,
                color = statusColor
            )
            if (status == RoastPlan.PlanStatus.INSUFFICIENT_DATA) {
                Text(
                    text = "Record another temperature to start ROR tracking.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            } else {
                Text(
                    text = "ROR: ${formatRor(feedback.actualRorFPerMin)}" +
                        "  •  Plan: ${formatRor(feedback.planRorFPerMin)}" +
                        "  (${formatRorDelta(feedback.rorDeltaFPerMin)})",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Text(
                    text = tempText,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

@Composable
private fun TemperatureEntryCard(
    timeLabel: String,
    temperatureF: Double,
    unit: TemperatureUnit,
    label: String? = null
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surface
        )
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 12.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column {
                if (label != null) {
                    Text(
                        text = label,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.tertiary,
                        fontWeight = FontWeight.SemiBold
                    )
                }
                Text(
                    text = timeLabel,
                    fontFamily = FontFamily.Monospace,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Text(
                text = formatTemp(temperatureF, unit),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.primary
            )
        }
    }
}
