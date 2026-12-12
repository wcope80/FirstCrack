package com.example.firstcrack

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.ui.Modifier
import com.example.firstcrack.data.AppPreferences
import com.example.firstcrack.data.ExportService
import com.example.firstcrack.data.RoastRepository
import com.example.firstcrack.data.local.RoastDatabase
import com.example.firstcrack.ui.theme.FirstCrackTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val database = RoastDatabase.getInstance(applicationContext)
        val repository = RoastRepository(database.roastDao())
        val exportService = ExportService(applicationContext)
        val appPreferences = AppPreferences(applicationContext)

        enableEdgeToEdge()
        setContent {
            FirstCrackTheme {
                Surface(
                    modifier = Modifier.fillMaxSize(),
                    color = MaterialTheme.colorScheme.background
                ) {
                    MainNavigation(
                        repository = repository,
                        exportService = exportService,
                        appPreferences = appPreferences
                    )
                }
            }
        }
    }
}
