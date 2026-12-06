package com.example.roastguide.data.local

import androidx.room.*
import com.example.roastguide.domain.roast.RoastPlan

@Entity(tableName = "roast_sessions")
data class RoastSessionEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val beanName: String,
    val roastDate: Long, // epoch millis
    val durationSeconds: Int,
    val roastLevel: String = "", // e.g. "Light", "Medium", "Dark"
    val notes: String = "",
    val firstCrackSeconds: Int? = null, // seconds since roast start, null if not marked
    val chargeTempF: Double? = null,
    val firstCrackTempF: Double? = null,
    val preBatchWeightG: Double? = null, // green bean weight before the roast, grams
    val postBatchWeightG: Double? = null, // roasted bean weight after cooling, grams
    val targetDropTempF: Double? = null, // planned drop/end temperature, °F
    val targetDurationSeconds: Int? = null, // planned total roast time from start to drop, seconds
    @ColumnInfo(defaultValue = "1.85")
    val targetCurveExponent: Double = RoastPlan.DEFAULT_CURVE_EXPONENT // 1.5 gentle .. 2.2 steep
)

@Entity(
    tableName = "temperature_readings",
    foreignKeys = [ForeignKey(
        entity = RoastSessionEntity::class,
        parentColumns = ["id"],
        childColumns = ["roastSessionId"],
        onDelete = ForeignKey.CASCADE
    )],
    indices = [Index("roastSessionId")]
)
data class TemperatureReadingEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val roastSessionId: Long,
    val timestampSeconds: Int, // seconds since roast start
    val temperatureF: Double,
    val isFirstCrack: Boolean = false
)

data class RoastWithReadings(
    @Embedded val session: RoastSessionEntity,
    @Relation(
        parentColumn = "id",
        entityColumn = "roastSessionId"
    )
    val readings: List<TemperatureReadingEntity>
)

fun RoastWithReadings.firstCrackReading(): TemperatureReadingEntity? =
    readings.firstOrNull { it.isFirstCrack }

fun RoastWithReadings.firstCrackSeconds(): Int? =
    firstCrackReading()?.timestampSeconds ?: session.firstCrackSeconds

fun RoastWithReadings.firstCrackTempF(): Double? =
    firstCrackReading()?.temperatureF ?: session.firstCrackTempF
