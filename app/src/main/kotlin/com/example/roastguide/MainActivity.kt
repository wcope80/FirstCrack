package com.example.roastguide

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.ui.Modifier
import com.example.roastguide.data.AppPreferences
import com.example.roastguide.data.ExportService
import com.example.roastguide.data.RoastRepository
import com.example.roastguide.data.local.RoastDatabase
import com.example.roastguide.ui.theme.FirstCrackTheme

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
