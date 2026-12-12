package com.example.firstcracks.data

import android.content.ContentValues
import android.content.Context
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import com.example.firstcracks.data.local.RoastWithReadings
import com.example.firstcracks.data.local.firstCrackSeconds
import com.example.firstcracks.data.local.firstCrackTempF
import com.example.firstcracks.domain.roast.RoastLevels
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File
import java.io.FileOutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Serializable
data class ExportedRoast(
    val beanName: String,
    val roastDate: String,
    val durationSeconds: Int,
    val roastLevel: String,
    val notes: String,
    val readings: List<ExportedReading>,
    val preBatchWeightG: Double? = null,
    val postBatchWeightG: Double? = null,
    val targetDropTempF: Double? = null,
    val targetDurationSeconds: Int? = null,
    val targetCurveExponent: Double,
    val firstCrackSeconds: Int? = null,
    val firstCrackTempF: Double? = null
)

@Serializable
data class ExportedReading(
    val timestampSeconds: Int,
    val temperatureF: Double,
    val isFirstCrack: Boolean = false
)

@Serializable
data class ExportedRoastCollection(
    val exportedAt: String,
    val roastCount: Int,
    val roasts: List<ExportedRoast>
)

class ExportService(private val context: Context) {

    private val json = Json { prettyPrint = true }
    private val dateFormat = SimpleDateFormat("yyyy-MM-dd_HH-mm-ss", Locale.US)
    private val displayDateFormat = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US)

    fun exportToJson(roast: RoastWithReadings): Result<String> {
        return try {
            val exported = toExportedRoast(roast)
            val jsonString = json.encodeToString(exported)
            val fileName = "roast_${sanitizeFileName(roast.session.beanName)}_${dateFormat.format(Date(roast.session.roastDate))}.json"
            Result.success(saveJson(fileName, jsonString))
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    fun exportAllToJson(roasts: List<RoastWithReadings>): Result<String> {
        return try {
            if (roasts.isEmpty()) return Result.failure(Exception("No roasts to export"))
            val collection = ExportedRoastCollection(
                exportedAt = displayDateFormat.format(Date()),
                roastCount = roasts.size,
                roasts = roasts.map(::toExportedRoast)
            )
            val jsonString = json.encodeToString(collection)
            val fileName = "all_roasts_${dateFormat.format(Date())}.json"
            Result.success(saveJson(fileName, jsonString))
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    private fun toExportedRoast(roast: RoastWithReadings): ExportedRoast =
        ExportedRoast(
            beanName = roast.session.beanName,
            roastDate = displayDateFormat.format(Date(roast.session.roastDate)),
            durationSeconds = roast.session.durationSeconds,
            roastLevel = RoastLevels.display(roast.session.roastLevel),
            notes = roast.session.notes,
            readings = roast.readings.map { reading ->
                ExportedReading(
                    timestampSeconds = reading.timestampSeconds,
                    temperatureF = reading.temperatureF,
                    isFirstCrack = reading.isFirstCrack
                )
            },
            preBatchWeightG = roast.session.preBatchWeightG,
            postBatchWeightG = roast.session.postBatchWeightG,
            targetDropTempF = roast.session.targetDropTempF,
            targetDurationSeconds = roast.session.targetDurationSeconds,
            targetCurveExponent = roast.session.targetCurveExponent,
            firstCrackSeconds = roast.firstCrackSeconds(),
            firstCrackTempF = roast.firstCrackTempF()
        )

    private fun saveJson(fileName: String, jsonString: String): String =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            saveWithMediaStore(fileName, jsonString)
        } else {
            saveToDownloads(fileName, jsonString)
        }

    private fun sanitizeFileName(name: String): String =
        name.replace(Regex("[^A-Za-z0-9._-]+"), "_").trim('_').ifBlank { "bean" }

    private fun saveWithMediaStore(fileName: String, content: String): String {
        val contentValues = ContentValues().apply {
            put(MediaStore.Downloads.DISPLAY_NAME, fileName)
            put(MediaStore.Downloads.MIME_TYPE, "application/json")
            put(MediaStore.Downloads.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS + "/FirstCrack")
        }

        val uri = context.contentResolver.insert(
            MediaStore.Downloads.EXTERNAL_CONTENT_URI,
            contentValues
        ) ?: throw Exception("Failed to create file")

        context.contentResolver.openOutputStream(uri)?.use { outputStream ->
            outputStream.write(content.toByteArray())
        } ?: throw Exception("Failed to write file")

        return "Downloads/FirstCrack/$fileName"
    }

    private fun saveToDownloads(fileName: String, content: String): String {
        val downloadsDir = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS)
        val roastDir = File(downloadsDir, "FirstCrack")
        if (!roastDir.exists()) roastDir.mkdirs()

        val file = File(roastDir, fileName)
        FileOutputStream(file).use { it.write(content.toByteArray()) }

        return file.absolutePath
    }
}
