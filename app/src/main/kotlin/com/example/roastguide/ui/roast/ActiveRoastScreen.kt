package com.example.roastguide.ui.roast

import android.media.AudioManager
import android.media.ToneGenerator
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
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
import androidx.compose.material.icons.filled.LocalFireDepartment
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
import com.example.roastguide.R
import com.example.roastguide.data.RoastRepository
import com.example.roastguide.data.TemperatureUnit
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

private val ROAST_LEVELS = listOf(
    "Light",
    "Light-Medium",
    "Medium",
    "Medium-Dark",
    "Dark",
    "Vienna",
    "French",
    "Italian"
)

@OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)
@Composable
fun ActiveRoastScreen(
    repository: RoastRepository,
    countdownBeepsEnabled: Boolean,
    temperatureUnit: TemperatureUnit,
    planTolerancePercent: Float,
    onRoastSaved: (Long) -> Unit,
    onViewHistory: () -> Unit,
    onOpenSettings: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: ActiveRoastViewModel = viewModel { ActiveRoastViewModel(repository) }
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val sessions by repository.getAllSessions().collectAsStateWithLifecycle(initialValue = emptyList())
    val beanSuggestions = remember(sessions) {
        sessions.map { it.beanName.trim() }
            .filter { it.isNotEmpty() }
            .distinctBy { it.lowercase() }
            .sortedBy { it.lowercase() }
    }
    val listState = rememberLazyListState()
    val snackbarHostState = remember { SnackbarHostState() }
    var showFinishDialog by remember { mutableStateOf(false) }
    var finalTempInput by remember { mutableStateOf("") }
    val unit = uiState.temperatureUnit

    LaunchedEffect(temperatureUnit) {
        viewModel.setTemperatureUnit(temperatureUnit)
    }

    LaunchedEffect(planTolerancePercent) {
        viewModel.setPlanTolerancePercent(planTolerancePercent)
    }

    // Keep the screen awake only while the roast clock is actually running.
    val view = LocalView.current
    DisposableEffect(uiState.isRunning) {
        view.keepScreenOn = uiState.isRunning
        onDispose { view.keepScreenOn = false }
    }

    // Optional minute countdown beeps: 55-59 short, minute mark (00) long.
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

    // Navigate when saved
    LaunchedEffect(uiState.savedSessionId) {
        uiState.savedSessionId?.let { sessionId ->
            onRoastSaved(sessionId)
            viewModel.resetRoast()
        }
    }

    // Surface validation/save errors above the bottom action bar.
    LaunchedEffect(uiState.errorMessage) {
        uiState.errorMessage?.let { message ->
            snackbarHostState.showSnackbar(message)
            viewModel.clearError()
        }
    }

    // Each stage starts at the top so the new controls are immediately visible.
    LaunchedEffect(uiState.stage) {
        listState.scrollToItem(0)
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
                            Text(
                                "First Crack",
                                fontWeight = FontWeight.Bold
                            )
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
        LazyColumn(
            state = listState,
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
            contentPadding = PaddingValues(vertical = 8.dp)
        ) {
            // Coffee bean above the timer, per the staged layout.
            item {
                BeanNameField(
                    value = uiState.beanName,
                    onValueChange = viewModel::updateBeanName,
                    suggestions = beanSuggestions,
                    modifier = Modifier.fillMaxWidth()
                )
            }

            if (uiState.stage == RoastStage.SETUP) {
                item {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        WeightInput(
                            value = uiState.preBatchWeightInput,
                            onValueChange = viewModel::updatePreBatchWeight,
                            label = "Batch Weight",
                            modifier = Modifier.weight(1f)
                        )
                        OutlinedTextField(
                            value = uiState.chargeTempInput,
                            onValueChange = viewModel::updateChargeTemp,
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
                            onValueChange = viewModel::updateTargetTemp,
                            label = { Text("Target Temp") },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                            modifier = Modifier.weight(1f),
                            singleLine = true,
                            suffix = { Text(unit.symbol) }
                        )
                        OutlinedTextField(
                            value = uiState.targetTimeInput,
                            onValueChange = viewModel::updateTargetTime,
                            label = { Text("Target Time") },
                            placeholder = { Text("MM:SS") },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Text),
                            modifier = Modifier.weight(1f),
                            singleLine = true
                        )
                    }
                }
                item {
                    TimerDisplay(
                        elapsedSeconds = uiState.elapsedSeconds,
                        isRunning = uiState.isRunning
                    )
                }
            } else {
                stickyHeader {
                    CompactTimerHeader(
                        elapsedSeconds = uiState.elapsedSeconds,
                        isRunning = uiState.isRunning
                    )
                }
            }

            when (uiState.stage) {
                RoastStage.SETUP -> {
                    item {
                        TimerControls(
                            stage = uiState.stage,
                            hasStarted = uiState.elapsedSeconds > 0,
                            canFinish = false,
                            onStart = viewModel::startTimer,
                            onFinish = {},
                            onReset = viewModel::resetRoast
                        )
                    }
                }

                RoastStage.ROASTING -> {
                    item {
                        TimerControls(
                            stage = uiState.stage,
                            hasStarted = uiState.elapsedSeconds > 0,
                            canFinish = uiState.recordings.isNotEmpty(),
                            onStart = viewModel::startTimer,
                            onFinish = { showFinishDialog = true },
                            onReset = viewModel::resetRoast
                        )
                    }

                    if (uiState.recordings.isEmpty()) {
                        item {
                            TurningPointCard(
                                turningPoint = null,
                                tempInput = uiState.turningPointTempInput,
                                onTempChange = viewModel::updateTurningPointTemp,
                                canMark = uiState.elapsedSeconds > 0 &&
                                    uiState.turningPointTempInput.toDoubleOrNull() != null,
                                onMark = viewModel::markTurningPoint,
                                unit = unit
                            )
                        }
                    }

                    item {
                        FirstCrackControl(
                            firstCrackSeconds = uiState.firstCrackSeconds,
                            tempInput = uiState.firstCrackTempInput,
                            onTempChange = viewModel::updateFirstCrackTemp,
                            canMark = uiState.firstCrackSeconds == null &&
                                uiState.elapsedSeconds > 0 &&
                                uiState.recordings.isNotEmpty(),
                            onMark = viewModel::markFirstCrack,
                            onClear = viewModel::clearFirstCrack,
                            unit = unit
                        )
                    }

                    item { HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp)) }

                    item {
                        TemperatureInput(
                            tempValue = uiState.currentTempInput,
                            onTempChange = viewModel::updateTempInput,
                            onRecord = viewModel::recordTemperature,
                            enabled = uiState.recordings.isNotEmpty(),
                            unit = unit
                        )
                    }

                    uiState.roastFeedback?.let { feedback ->
                        item {
                            RoastFeedbackCard(feedback = feedback, unit = unit)
                        }
                    }

                    val chargeTemp = uiState.chargeTempInput.toDoubleOrNull()
                    val periodicReadings = uiState.recordings.drop(1)
                    if (uiState.recordings.isNotEmpty() || chargeTemp != null) {
                        item {
                            Text(
                                "Temperature Log",
                                style = MaterialTheme.typography.titleMedium,
                                modifier = Modifier.padding(top = 8.dp)
                            )
                        }

                        items(periodicReadings.asReversed()) { entry ->
                            TemperatureEntryCard(entry = entry, unit = unit)
                        }

                        uiState.recordings.firstOrNull()?.let { tp ->
                            item {
                                TemperatureEntryCard(entry = tp, unit = unit, label = "Turning Point")
                            }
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

                RoastStage.FINISHING -> {
                    item {
                        FinishSummaryCard(
                            beanName = uiState.beanName,
                            durationSeconds = uiState.elapsedSeconds,
                            chargeTempInput = uiState.chargeTempInput,
                            preBatchWeightInput = uiState.preBatchWeightInput,
                            postBatchWeightInput = uiState.postBatchWeightInput,
                            turningPoint = uiState.recordings.firstOrNull(),
                            firstCrackSeconds = uiState.firstCrackSeconds,
                            firstCrackTempInput = uiState.firstCrackTempInput,
                            readingCount = uiState.recordings.size,
                            targetTempInput = uiState.targetTempInput,
                            targetTimeInput = uiState.targetTimeInput,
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
                                onValueChange = viewModel::updatePreBatchWeight,
                                label = "Pre-Batch",
                                modifier = Modifier.weight(1f)
                            )
                            WeightInput(
                                value = uiState.postBatchWeightInput,
                                onValueChange = viewModel::updatePostBatchWeight,
                                label = "Post-Batch",
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }

                    item {
                        OutlinedTextField(
                            value = uiState.notes,
                            onValueChange = viewModel::updateNotes,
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
                            onSelect = viewModel::updateRoastLevel
                        )
                    }

                    item {
                        TextButton(
                            onClick = viewModel::backToRoasting,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text("Back to Roasting")
                        }
                    }
                }
            }

            // Bottom spacer
            item { Spacer(Modifier.height(16.dp)) }
        }
    }

    if (showFinishDialog) {
        AlertDialog(
            onDismissRequest = { showFinishDialog = false },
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
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        if (finalTempInput.toDoubleOrNull() != null) {
                            viewModel.finishRoast(finalTempInput)
                            finalTempInput = ""
                            showFinishDialog = false
                        } else {
                            viewModel.finishRoast(finalTempInput)
                        }
                    }
                ) {
                    Text("Finish")
                }
            },
            dismissButton = {
                TextButton(onClick = { showFinishDialog = false }) {
                    Text("Cancel")
                }
            }
        )
    }
}

/** Setup captures batch/charge, roasting captures turning point/first crack/temps, finishing captures notes/level. */
private fun stageLabel(stage: RoastStage): String = when (stage) {
    RoastStage.SETUP -> "Setup"
    RoastStage.ROASTING -> "Roasting"
    RoastStage.FINISHING -> "Cooling & Finish"
}

/**
 * The top bar always stays above the keyboard, so repeating the elapsed time here keeps it
 * visible while a temperature field is focused and the main timer card has scrolled away.
 */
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
        if (trimmed.isEmpty()) {
            suggestions
        } else {
            suggestions.filter { it.contains(trimmed, ignoreCase = true) }
        }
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
private fun FirstCrackControl(
    firstCrackSeconds: Int?,
    tempInput: String,
    onTempChange: (String) -> Unit,
    canMark: Boolean,
    onMark: () -> Unit,
    onClear: () -> Unit,
    unit: TemperatureUnit
) {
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
                    Icons.Default.LocalFireDepartment,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.tertiary
                )
                Spacer(Modifier.width(10.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        "First Crack",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold
                    )
                    if (firstCrackSeconds == null) {
                        Text(
                            if (canMark) {
                                "Tap when you hear the first pops"
                            } else {
                                "Mark the turning point first"
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    } else {
                        Text(
                            "Marked at ${formatSeconds(firstCrackSeconds)}",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.tertiary,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
                if (firstCrackSeconds != null) {
                    TextButton(onClick = onClear) {
                        Text("Clear")
                    }
                }
            }

            if (firstCrackSeconds == null) {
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
    firstCrackSeconds: Int?,
    firstCrackTempInput: String,
    readingCount: Int,
    targetTempInput: String,
    targetTimeInput: String,
    unit: TemperatureUnit
) {
    val preWeight = preBatchWeightInput.toDoubleOrNull()
    val postWeight = postBatchWeightInput.toDoubleOrNull()
    val weightLossText = if (preWeight != null && postWeight != null && preWeight > 0.0) {
        val loss = preWeight - postWeight
        String.format(Locale.US, "%.1f g (%.1f%%)", loss, loss / preWeight * 100.0)
    } else {
        null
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
            if (targetTimeInput.isNotBlank()) {
                SummaryRow("Target Time", targetTimeInput)
            }
            if (targetTempInput.isNotBlank()) {
                SummaryRow("Target Drop Temp", formatTempInput(targetTempInput, unit))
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
                firstCrackSeconds?.let { seconds ->
                    val temp = firstCrackTempInput.toDoubleOrNull()
                    if (temp != null) {
                        "${formatSeconds(seconds)}  •  ${String.format(Locale.US, "%.1f%s", temp, unit.symbol)}"
                    } else {
                        formatSeconds(seconds)
                    }
                } ?: "—"
            )
            firstCrackSeconds?.let { crack ->
                val devSeconds = (durationSeconds - crack).coerceAtLeast(0)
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
    val selectedIndex = ROAST_LEVELS.indexOf(selected).takeIf { it >= 0 } ?: 2
    Column {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                "Roast Level",
                style = MaterialTheme.typography.labelMedium
            )
            Text(
                selected,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.primary
            )
        }
        Slider(
            value = selectedIndex.toFloat(),
            onValueChange = { value ->
                onSelect(ROAST_LEVELS[value.roundToInt().coerceIn(ROAST_LEVELS.indices)])
            },
            valueRange = 0f..ROAST_LEVELS.lastIndex.toFloat(),
            steps = ROAST_LEVELS.size - 2,
            modifier = Modifier.fillMaxWidth()
        )
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                ROAST_LEVELS.first(),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Text(
                ROAST_LEVELS.last(),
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
private fun TemperatureEntryCard(entry: TempEntry, unit: TemperatureUnit, label: String? = null) {
    TemperatureEntryCard(
        timeLabel = formatSeconds(entry.timestampSeconds),
        temperatureF = entry.temperatureF,
        unit = unit,
        label = label
    )
}

@Composable
private fun RoastFeedbackCard(feedback: RoastFeedbackUi, unit: TemperatureUnit) {
    val deltaDisplay = unit.fromFahrenheit(abs(feedback.tempDeltaF))
    val deltaText = when {
        feedback.withinTolerance -> "On plan"
        feedback.tempDeltaF > 0 -> String.format(Locale.US, "%.1f%s above plan", deltaDisplay, unit.symbol)
        else -> String.format(Locale.US, "%.1f%s below plan", deltaDisplay, unit.symbol)
    }
    val statusColor = when {
        feedback.withinTolerance -> MaterialTheme.colorScheme.tertiary
        feedback.tempDeltaF > 0 -> MaterialTheme.colorScheme.error
        else -> MaterialTheme.colorScheme.primary
    }

    fun formatRor(rorFPerMin: Double?): String {
        if (rorFPerMin == null) return "—"
        val value = if (unit == TemperatureUnit.CELSIUS) rorFPerMin / 1.8 else rorFPerMin
        return String.format(Locale.US, "%.1f%s/min", value, unit.symbol)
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
                text = deltaText,
                style = MaterialTheme.typography.bodyLarge,
                fontWeight = FontWeight.Bold,
                color = statusColor
            )
            Text(
                text = "ROR now: ${formatRor(feedback.actualRorFPerMin)}  •  Plan ROR: ${formatRor(feedback.planRorFPerMin)}",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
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
