package com.example.roastguide.data

import android.content.ContentValues
import android.content.Context
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import com.example.roastguide.data.local.RoastWithReadings
import com.example.roastguide.data.local.firstCrackSeconds
import com.example.roastguide.data.local.firstCrackTempF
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
    val firstCrackSeconds: Int? = null,
    val firstCrackTempF: Double? = null
)

@Serializable
data class ExportedReading(
    val timestampSeconds: Int,
    val temperatureF: Double,
    val isFirstCrack: Boolean = false
)

class ExportService(private val context: Context) {

    private val json = Json { prettyPrint = true }
    private val dateFormat = SimpleDateFormat("yyyy-MM-dd_HH-mm-ss", Locale.US)
    private val displayDateFormat = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US)

    fun exportToJson(roast: RoastWithReadings): Result<String> {
        return try {
            val exported = ExportedRoast(
                beanName = roast.session.beanName,
                roastDate = displayDateFormat.format(Date(roast.session.roastDate)),
                durationSeconds = roast.session.durationSeconds,
                roastLevel = roast.session.roastLevel,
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
                firstCrackSeconds = roast.firstCrackSeconds(),
                firstCrackTempF = roast.firstCrackTempF()
            )

            val jsonString = json.encodeToString(exported)
            val fileName = "roast_${roast.session.beanName.replace(" ", "_")}_${dateFormat.format(Date(roast.session.roastDate))}.json"

            val filePath = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                saveWithMediaStore(fileName, jsonString)
            } else {
                saveToDownloads(fileName, jsonString)
            }

            Result.success(filePath)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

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
