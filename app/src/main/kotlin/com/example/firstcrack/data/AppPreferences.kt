package com.example.firstcrack.data

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.Locale

enum class TemperatureUnit(val symbol: String, val label: String) {
    FAHRENHEIT("°F", "Fahrenheit"),
    CELSIUS("°C", "Celsius");

    fun toFahrenheit(value: Double): Double = when (this) {
        FAHRENHEIT -> value
        CELSIUS -> value * 9.0 / 5.0 + 32.0
    }

    fun fromFahrenheit(valueF: Double): Double = when (this) {
        FAHRENHEIT -> valueF
        CELSIUS -> (valueF - 32.0) * 5.0 / 9.0
    }

    fun format(valueF: Double): String =
        String.format(Locale.US, "%.1f%s", fromFahrenheit(valueF), symbol)

    fun formatInput(input: String): String =
        input.toDoubleOrNull()?.let {
            String.format(Locale.US, "%.1f%s", it, symbol)
        } ?: "—"
}

class AppPreferences(context: Context) {
    private val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    private val _countdownBeepsEnabled = MutableStateFlow(
        prefs.getBoolean(KEY_COUNTDOWN_BEEPS, false)
    )
    val countdownBeepsEnabled: StateFlow<Boolean> = _countdownBeepsEnabled.asStateFlow()

    private val _temperatureUnit = MutableStateFlow(
        TemperatureUnit.valueOf(
            prefs.getString(KEY_TEMPERATURE_UNIT, TemperatureUnit.FAHRENHEIT.name)
                ?: TemperatureUnit.FAHRENHEIT.name
        )
    )
    val temperatureUnit: StateFlow<TemperatureUnit> = _temperatureUnit.asStateFlow()

    private val _planTolerancePercent = MutableStateFlow(
        prefs.getFloat(KEY_PLAN_TOLERANCE_PERCENT, DEFAULT_PLAN_TOLERANCE_PERCENT)
    )
    val planTolerancePercent: StateFlow<Float> = _planTolerancePercent.asStateFlow()

    fun setCountdownBeepsEnabled(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_COUNTDOWN_BEEPS, enabled).apply()
        _countdownBeepsEnabled.value = enabled
    }

    fun setTemperatureUnit(unit: TemperatureUnit) {
        prefs.edit().putString(KEY_TEMPERATURE_UNIT, unit.name).apply()
        _temperatureUnit.value = unit
    }

    fun setPlanTolerancePercent(percent: Float) {
        val clamped = percent.coerceIn(MIN_PLAN_TOLERANCE_PERCENT, MAX_PLAN_TOLERANCE_PERCENT)
        prefs.edit().putFloat(KEY_PLAN_TOLERANCE_PERCENT, clamped).apply()
        _planTolerancePercent.value = clamped
    }

    private val _rorToleranceFraction = MutableStateFlow(
        prefs.getFloat(KEY_ROR_TOLERANCE_FRACTION, DEFAULT_ROR_TOLERANCE_FRACTION.toFloat())
    )
    val rorToleranceFraction: StateFlow<Float> = _rorToleranceFraction.asStateFlow()

    fun setRorToleranceFraction(fraction: Float) {
        val clamped = fraction.coerceIn(MIN_ROR_TOLERANCE_FRACTION, MAX_ROR_TOLERANCE_FRACTION)
        prefs.edit().putFloat(KEY_ROR_TOLERANCE_FRACTION, clamped).apply()
        _rorToleranceFraction.value = clamped
    }

    private val _rorToleranceFloorFPerMin = MutableStateFlow(
        prefs.getFloat(KEY_ROR_TOLERANCE_FLOOR_F_PER_MIN, DEFAULT_ROR_TOLERANCE_FLOOR_F_PER_MIN.toFloat())
    )
    val rorToleranceFloorFPerMin: StateFlow<Float> = _rorToleranceFloorFPerMin.asStateFlow()

    fun setRorToleranceFloorFPerMin(floor: Float) {
        val clamped = floor.coerceIn(MIN_ROR_TOLERANCE_FLOOR_F_PER_MIN, MAX_ROR_TOLERANCE_FLOOR_F_PER_MIN)
        prefs.edit().putFloat(KEY_ROR_TOLERANCE_FLOOR_F_PER_MIN, clamped).apply()
        _rorToleranceFloorFPerMin.value = clamped
    }

    companion object {
        private const val PREFS_NAME = "app_settings"
        private const val KEY_COUNTDOWN_BEEPS = "countdown_beeps_enabled"
        private const val KEY_TEMPERATURE_UNIT = "temperature_unit"
        private const val KEY_PLAN_TOLERANCE_PERCENT = "plan_tolerance_percent"
        private const val KEY_ROR_TOLERANCE_FRACTION = "ror_tolerance_fraction"
        private const val KEY_ROR_TOLERANCE_FLOOR_F_PER_MIN = "ror_tolerance_floor_f_per_min"
        const val DEFAULT_PLAN_TOLERANCE_PERCENT = 7.5f
        const val MIN_PLAN_TOLERANCE_PERCENT = 2f
        const val MAX_PLAN_TOLERANCE_PERCENT = 15f
        const val DEFAULT_ROR_TOLERANCE_FRACTION: Float = 0.15f
        const val MIN_ROR_TOLERANCE_FRACTION: Float = 0.05f
        const val MAX_ROR_TOLERANCE_FRACTION: Float = 0.30f
        const val DEFAULT_ROR_TOLERANCE_FLOOR_F_PER_MIN: Float = 2.0f
        const val MIN_ROR_TOLERANCE_FLOOR_F_PER_MIN: Float = 1.0f
        const val MAX_ROR_TOLERANCE_FLOOR_F_PER_MIN: Float = 5.0f
    }
}
