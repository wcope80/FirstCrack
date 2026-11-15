package com.example.roastguide.ui.roast

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.roastguide.data.RoastRepository
import com.example.roastguide.data.TemperatureUnit
import com.example.roastguide.data.local.RoastSessionEntity
import com.example.roastguide.data.local.TemperatureReadingEntity
import com.example.roastguide.domain.roast.RoastPlan
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class TempEntry(
    val timestampSeconds: Int,
    val temperatureF: Double
)

data class RoastFeedbackUi(
    val tempDeltaF: Double,
    val actualRorFPerMin: Double?,
    val planRorFPerMin: Double,
    val withinTolerance: Boolean
)

/** The active roast moves through three stages: setup, roasting, then cooling/finish. */
enum class RoastStage { SETUP, ROASTING, FINISHING }

data class ActiveRoastUiState(
    val stage: RoastStage = RoastStage.SETUP,
    val isRunning: Boolean = false,
    val elapsedSeconds: Int = 0,
    val currentTempInput: String = "",
    val beanName: String = "",
    val preBatchWeightInput: String = "",
    val postBatchWeightInput: String = "",
    val chargeTempInput: String = "",
    val targetTempInput: String = "",
    val targetTimeInput: String = "",
    val turningPointTempInput: String = "",
    val roastLevel: String = "Medium",
    val notes: String = "",
    val recordings: List<TempEntry> = emptyList(),
    val firstCrackSeconds: Int? = null,
    val firstCrackTempInput: String = "",
    val isSaving: Boolean = false,
    val savedSessionId: Long? = null,
    val errorMessage: String? = null,
    val temperatureUnit: TemperatureUnit = TemperatureUnit.FAHRENHEIT,
    val roastFeedback: RoastFeedbackUi? = null
)

class ActiveRoastViewModel(private val repository: RoastRepository) : ViewModel() {

    private val _uiState = MutableStateFlow(ActiveRoastUiState())
    val uiState: StateFlow<ActiveRoastUiState> = _uiState.asStateFlow()

    private var timerJob: Job? = null
    private var planToleranceFraction: Double = 0.075

    fun setPlanTolerancePercent(percent: Float) {
        planToleranceFraction = (percent / 100f).toDouble()
        val state = _uiState.value
        if (state.recordings.isNotEmpty()) {
            _uiState.update { it.copy(roastFeedback = computeFeedback(it, it.recordings)) }
        }
    }

    fun startTimer() {
        if (_uiState.value.isRunning) return
        _uiState.update { it.copy(isRunning = true, stage = RoastStage.ROASTING) }
        timerJob = viewModelScope.launch {
            while (_uiState.value.isRunning) {
                delay(1000)
                _uiState.update { it.copy(elapsedSeconds = it.elapsedSeconds + 1) }
            }
        }
    }

    fun pauseTimer() {
        _uiState.update { it.copy(isRunning = false) }
        timerJob?.cancel()
    }

    /** Dump to cooling: record the final temperature, stop the clock, and show the post-roast form. */
    fun finishRoast(finalTempInput: String) {
        val state = _uiState.value
        if (state.stage != RoastStage.ROASTING || state.recordings.isEmpty()) return
        val temp = finalTempInput.toDoubleOrNull()?.let { state.temperatureUnit.toFahrenheit(it) } ?: run {
            _uiState.update { it.copy(errorMessage = "Enter a valid final temperature") }
            return
        }
        timerJob?.cancel()
        _uiState.update {
            val updatedRecordings = it.recordings + TempEntry(
                timestampSeconds = it.elapsedSeconds,
                temperatureF = temp
            )
            it.copy(
                isRunning = false,
                stage = RoastStage.FINISHING,
                recordings = updatedRecordings,
                roastFeedback = computeFeedback(it, updatedRecordings)
            )
        }
    }

    /** Return from cooling to the roast controls without losing the roast data. */
    fun backToRoasting() {
        if (_uiState.value.stage != RoastStage.FINISHING) return
        _uiState.update { it.copy(stage = RoastStage.ROASTING) }
    }

    fun resetRoast() {
        timerJob?.cancel()
        _uiState.value = ActiveRoastUiState()
    }

    fun updateTempInput(temp: String) {
        _uiState.update { it.copy(currentTempInput = temp) }
    }

    fun updateBeanName(name: String) {
        _uiState.update { it.copy(beanName = name) }
    }

    fun updatePreBatchWeight(weight: String) {
        _uiState.update { it.copy(preBatchWeightInput = weight) }
    }

    fun updatePostBatchWeight(weight: String) {
        _uiState.update { it.copy(postBatchWeightInput = weight) }
    }

    fun updateChargeTemp(temp: String) {
        _uiState.update { it.copy(chargeTempInput = temp) }
    }

    fun updateTargetTemp(temp: String) {
        _uiState.update { it.copy(targetTempInput = temp) }
    }

    fun updateTargetTime(time: String) {
        _uiState.update { it.copy(targetTimeInput = time) }
    }

    private fun parseTargetDurationSeconds(input: String): Int? {
        val trimmed = input.trim()
        if (trimmed.isEmpty()) return null
        return if (trimmed.contains(":")) {
            val parts = trimmed.split(":")
            if (parts.size != 2) return null
            val minutes = parts[0].toIntOrNull() ?: return null
            val seconds = parts[1].toIntOrNull() ?: return null
            if (minutes < 0 || seconds !in 0..59) return null
            minutes * 60 + seconds
        } else {
            val minutes = trimmed.toIntOrNull() ?: return null
            if (minutes < 0) return null
            minutes * 60
        }
    }

    private fun computeFeedback(
        state: ActiveRoastUiState,
        recordings: List<TempEntry>
    ): RoastFeedbackUi? {
        if (recordings.isEmpty()) return null
        val turningPoint = recordings.first()
        val targetDropTempF = state.targetTempInput.toDoubleOrNull()?.let {
            state.temperatureUnit.toFahrenheit(it)
        }
        val targetDurationSeconds = parseTargetDurationSeconds(state.targetTimeInput)?.takeIf { it > 0 }
        val plan = RoastPlan.build(
            anchorTimeSec = turningPoint.timestampSeconds,
            anchorTempF = turningPoint.temperatureF,
            targetTimeSec = targetDurationSeconds,
            targetTempF = targetDropTempF
        ) ?: return null

        val latest = recordings.last()
        val prev = recordings.getOrNull(recordings.lastIndex - 1)
        val actualRor = prev?.let {
            RoastPlan.actualRorFPerMin(it.timestampSeconds, it.temperatureF, latest.timestampSeconds, latest.temperatureF)
        }
        val fb = RoastPlan.feedback(
            plan = plan,
            currentTimeSec = latest.timestampSeconds,
            currentTempF = latest.temperatureF,
            actualRorFPerMin = actualRor,
            toleranceFraction = planToleranceFraction
        )
        return RoastFeedbackUi(
            tempDeltaF = fb.tempDeltaF,
            actualRorFPerMin = fb.actualRorFPerMin,
            planRorFPerMin = fb.planRorFPerMin,
            withinTolerance = fb.withinTolerance
        )
    }

    fun updateTurningPointTemp(temp: String) {
        _uiState.update { it.copy(turningPointTempInput = temp) }
    }

    fun updateFirstCrackTemp(temp: String) {
        _uiState.update { it.copy(firstCrackTempInput = temp) }
    }

    fun updateRoastLevel(level: String) {
        _uiState.update { it.copy(roastLevel = level) }
    }

    fun updateNotes(notes: String) {
        _uiState.update { it.copy(notes = notes) }
    }

    fun setTemperatureUnit(unit: TemperatureUnit) {
        _uiState.update { it.copy(temperatureUnit = unit) }
    }

    /** The first temperature after charge is the turning point, so it doubles as the first reading. */
    fun markTurningPoint() {
        val state = _uiState.value
        if (state.stage != RoastStage.ROASTING) return
        if (state.recordings.isNotEmpty() || state.elapsedSeconds <= 0) return
        val temp = state.turningPointTempInput.toDoubleOrNull()?.let {
            state.temperatureUnit.toFahrenheit(it)
        } ?: return
        _uiState.update {
            val updatedRecordings = it.recordings + TempEntry(
                timestampSeconds = it.elapsedSeconds,
                temperatureF = temp
            )
            it.copy(
                recordings = updatedRecordings,
                turningPointTempInput = "",
                roastFeedback = computeFeedback(it, updatedRecordings)
            )
        }
    }

    fun markFirstCrack() {
        val state = _uiState.value
        if (state.stage != RoastStage.ROASTING) return
        if (state.recordings.isEmpty()) {
            _uiState.update { it.copy(errorMessage = "Mark the turning point first") }
            return
        }
        if (state.firstCrackSeconds != null || state.elapsedSeconds <= 0) return
        _uiState.update { it.copy(firstCrackSeconds = it.elapsedSeconds) }
    }

    fun clearFirstCrack() {
        _uiState.update { it.copy(firstCrackSeconds = null) }
    }

    fun recordTemperature() {
        val state = _uiState.value
        if (state.stage != RoastStage.ROASTING) return
        if (state.recordings.isEmpty()) {
            _uiState.update { it.copy(errorMessage = "Mark the turning point first") }
            return
        }
        val temp = state.currentTempInput.toDoubleOrNull()?.let {
            state.temperatureUnit.toFahrenheit(it)
        } ?: return

        val entry = TempEntry(
            timestampSeconds = state.elapsedSeconds,
            temperatureF = temp
        )
        _uiState.update {
            val updatedRecordings = it.recordings + entry
            it.copy(
                recordings = updatedRecordings,
                currentTempInput = "",
                roastFeedback = computeFeedback(it, updatedRecordings)
            )
        }
    }

    fun saveRoast() {
        val state = _uiState.value
        if (state.stage != RoastStage.FINISHING) return
        if (state.beanName.isBlank()) {
            _uiState.update { it.copy(errorMessage = "Please enter a bean name") }
            return
        }
        if (state.recordings.isEmpty()) {
            _uiState.update { it.copy(errorMessage = "Mark the turning point before saving") }
            return
        }

        pauseTimer()
        _uiState.update { it.copy(isSaving = true, errorMessage = null) }

        viewModelScope.launch {
            try {
                val targetDropTempF = state.targetTempInput.toDoubleOrNull()?.let {
                    state.temperatureUnit.toFahrenheit(it)
                }
                val targetDurationSeconds = parseTargetDurationSeconds(state.targetTimeInput)
                    ?.takeIf { it > 0 }

                val session = RoastSessionEntity(
                    beanName = state.beanName,
                    roastDate = System.currentTimeMillis(),
                    durationSeconds = state.elapsedSeconds,
                    roastLevel = state.roastLevel,
                    notes = state.notes,
                    firstCrackSeconds = state.firstCrackSeconds,
                    chargeTempF = state.chargeTempInput.toDoubleOrNull()?.let {
                        state.temperatureUnit.toFahrenheit(it)
                    },
                    firstCrackTempF = if (state.firstCrackSeconds != null) {
                        state.firstCrackTempInput.toDoubleOrNull()?.let {
                            state.temperatureUnit.toFahrenheit(it)
                        }
                    } else {
                        null
                    },
                    preBatchWeightG = state.preBatchWeightInput.toDoubleOrNull(),
                    postBatchWeightG = state.postBatchWeightInput.toDoubleOrNull(),
                    targetDropTempF = targetDropTempF,
                    targetDurationSeconds = targetDurationSeconds
                )
                val sessionId = repository.createSession(session)

                val readings = state.recordings.map { entry ->
                    TemperatureReadingEntity(
                        roastSessionId = sessionId,
                        timestampSeconds = entry.timestampSeconds,
                        temperatureF = entry.temperatureF
                    )
                }
                repository.addReadings(readings)

                _uiState.update { it.copy(isSaving = false, savedSessionId = sessionId) }
            } catch (e: Exception) {
                _uiState.update {
                    it.copy(isSaving = false, errorMessage = "Failed to save: ${e.message}")
                }
            }
        }
    }

    fun clearError() {
        _uiState.update { it.copy(errorMessage = null) }
    }

    override fun onCleared() {
        super.onCleared()
        timerJob?.cancel()
    }
}
