package com.example.firstcrack.ui.roast

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.firstcrack.data.AppPreferences
import com.example.firstcrack.data.RoastRepository
import com.example.firstcrack.data.TemperatureUnit
import com.example.firstcrack.data.local.RoastSessionEntity
import com.example.firstcrack.data.local.TemperatureReadingEntity
import com.example.firstcrack.domain.roast.RoastLevels
import com.example.firstcrack.domain.roast.RoastPlan
import com.example.firstcrack.domain.roast.parseTargetDurationSeconds
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class TempEntry(
    val timestampSeconds: Int,
    val temperatureF: Double,
    val isFirstCrack: Boolean = false
)

data class RoastFeedbackUi(
    val status: RoastPlan.PlanStatus,
    val tempDeltaF: Double,
    val actualRorFPerMin: Double?,
    val planRorFPerMin: Double,
    val rorDeltaFPerMin: Double?,
    val tempWithinTolerance: Boolean,
    val rorWithinTolerance: Boolean
) {
    val withinTolerance: Boolean get() = status == RoastPlan.PlanStatus.ON_PLAN
}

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
    val targetCurveExponent: Double = RoastPlan.DEFAULT_CURVE_EXPONENT,
    val turningPointTempInput: String = "",
    val roastLevel: String = RoastLevels.DEFAULT,
    val notes: String = "",
    val recordings: List<TempEntry> = emptyList(),
    val markNextReadingAsFirstCrack: Boolean = false,
    val isSaving: Boolean = false,
    val savedSessionId: Long? = null,
    val errorMessage: String? = null,
    val temperatureUnit: TemperatureUnit = TemperatureUnit.FAHRENHEIT,
    val roastFeedback: RoastFeedbackUi? = null
) {
    val hasFirstCrack: Boolean get() = recordings.any { it.isFirstCrack }
    val firstCrackEntry: TempEntry? get() = recordings.firstOrNull { it.isFirstCrack }
}

class ActiveRoastViewModel(
    private val repository: RoastRepository,
    private val rorToleranceFraction: Double = 0.15,
    private val rorToleranceFloorFPerMin: Double = 2.0
) : ViewModel() {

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
            val markFc = it.markNextReadingAsFirstCrack && !it.hasFirstCrack
            val updatedRecordings = it.recordings + TempEntry(
                timestampSeconds = it.elapsedSeconds,
                temperatureF = temp,
                isFirstCrack = markFc
            )
            it.copy(
                isRunning = false,
                stage = RoastStage.FINISHING,
                recordings = updatedRecordings,
                markNextReadingAsFirstCrack = false,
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

    fun updateTargetCurveExponent(exponent: Double) {
        _uiState.update { state ->
            val updated = state.copy(
                targetCurveExponent = RoastPlan.sanitizeCurveExponent(exponent)
            )
            if (updated.recordings.isNotEmpty()) {
                updated.copy(roastFeedback = computeFeedback(updated, updated.recordings))
            } else {
                updated
            }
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
            targetTempF = targetDropTempF,
            curveExponent = state.targetCurveExponent
        ) ?: return null

        val latest = recordings.last()
        val actualRor = smoothedRor(recordings)
        val fb = RoastPlan.feedback(
            plan = plan,
            currentTimeSec = latest.timestampSeconds,
            currentTempF = latest.temperatureF,
            actualRorFPerMin = actualRor,
            toleranceFraction = planToleranceFraction,
            rorToleranceFraction = rorToleranceFraction,
            rorToleranceFloorFPerMin = rorToleranceFloorFPerMin
        )
        return RoastFeedbackUi(
            status = fb.status,
            tempDeltaF = fb.tempDeltaF,
            actualRorFPerMin = fb.actualRorFPerMin,
            planRorFPerMin = fb.planRorFPerMin,
            rorDeltaFPerMin = fb.rorDeltaFPerMin,
            tempWithinTolerance = fb.tempWithinTolerance,
            rorWithinTolerance = fb.rorWithinTolerance
        )
    }

    /**
     * ROR across the last three readings to keep a single noisy interval from flipping the
     * status. Falls back to the last interval when only two readings exist, or when the
     * wider span has duplicate timestamps, and returns null when no valid span exists.
     */
    private fun smoothedRor(recordings: List<TempEntry>): Double? {
        if (recordings.size < 2) return null
        val latest = recordings.last()
        val prev = recordings[recordings.lastIndex - 1]
        val fallback = RoastPlan.actualRorFPerMin(
            prev.timestampSeconds,
            prev.temperatureF,
            latest.timestampSeconds,
            latest.temperatureF
        )
        if (recordings.size < 3) return fallback
        val oldest = recordings[recordings.lastIndex - 2]
        return RoastPlan.actualRorFPerMin(
            oldest.timestampSeconds,
            oldest.temperatureF,
            latest.timestampSeconds,
            latest.temperatureF
        ) ?: fallback
    }

    fun updateTurningPointTemp(temp: String) {
        _uiState.update { it.copy(turningPointTempInput = temp) }
    }

    fun updateMarkNextReadingAsFirstCrack(mark: Boolean) {
        _uiState.update { state ->
            if (state.hasFirstCrack) state else state.copy(markNextReadingAsFirstCrack = mark)
        }
    }

    fun updateRoastLevel(level: String) {
        _uiState.update { it.copy(roastLevel = RoastLevels.normalize(level)) }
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
                temperatureF = temp,
                isFirstCrack = false
            )
            it.copy(
                recordings = updatedRecordings,
                turningPointTempInput = "",
                roastFeedback = computeFeedback(it, updatedRecordings)
            )
        }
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

        _uiState.update {
            val markFc = it.markNextReadingAsFirstCrack && !it.hasFirstCrack
            val entry = TempEntry(
                timestampSeconds = it.elapsedSeconds,
                temperatureF = temp,
                isFirstCrack = markFc
            )
            val updatedRecordings = it.recordings + entry
            it.copy(
                recordings = updatedRecordings,
                currentTempInput = "",
                markNextReadingAsFirstCrack = false,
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
                    roastLevel = RoastLevels.normalize(state.roastLevel),
                    notes = state.notes,
                    firstCrackSeconds = null,
                    chargeTempF = state.chargeTempInput.toDoubleOrNull()?.let {
                        state.temperatureUnit.toFahrenheit(it)
                    },
                    firstCrackTempF = null,
                    preBatchWeightG = state.preBatchWeightInput.toDoubleOrNull(),
                    postBatchWeightG = state.postBatchWeightInput.toDoubleOrNull(),
                    targetDropTempF = targetDropTempF,
                    targetDurationSeconds = targetDurationSeconds,
                    targetCurveExponent = RoastPlan.sanitizeCurveExponent(state.targetCurveExponent)
                )
                val sessionId = repository.createSession(session)

                val readings = state.recordings.map { entry ->
                    TemperatureReadingEntity(
                        roastSessionId = sessionId,
                        timestampSeconds = entry.timestampSeconds,
                        temperatureF = entry.temperatureF,
                        isFirstCrack = entry.isFirstCrack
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
