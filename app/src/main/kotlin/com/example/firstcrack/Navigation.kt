package com.example.firstcrack

import androidx.compose.runtime.Composable
import androidx.navigation3.runtime.entryProvider
import androidx.navigation3.runtime.rememberNavBackStack
import androidx.navigation3.ui.NavDisplay
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.firstcrack.data.AppPreferences
import com.example.firstcrack.data.RoastRepository
import com.example.firstcrack.data.ExportService
import com.example.firstcrack.ui.roast.ActiveRoastScreen
import com.example.firstcrack.ui.history.RoastHistoryScreen
import com.example.firstcrack.ui.detail.RoastDetailScreen
import com.example.firstcrack.ui.settings.SettingsScreen

@Composable
fun MainNavigation(
    repository: RoastRepository,
    exportService: ExportService,
    appPreferences: AppPreferences
) {
    val backStack = rememberNavBackStack(ActiveRoast)
    val countdownBeepsEnabled by appPreferences.countdownBeepsEnabled.collectAsStateWithLifecycle()
    val temperatureUnit by appPreferences.temperatureUnit.collectAsStateWithLifecycle()
    val planTolerancePercent by appPreferences.planTolerancePercent.collectAsStateWithLifecycle()
    val rorToleranceFraction by appPreferences.rorToleranceFraction.collectAsStateWithLifecycle()
    val rorToleranceFloorFPerMin by appPreferences.rorToleranceFloorFPerMin.collectAsStateWithLifecycle()

    NavDisplay(
        backStack = backStack,
        onBack = { backStack.removeLastOrNull() },
        entryProvider = entryProvider {
            entry<ActiveRoast> {
                ActiveRoastScreen(
                    repository = repository,
                    countdownBeepsEnabled = countdownBeepsEnabled,
                    temperatureUnit = temperatureUnit,
                    planTolerancePercent = planTolerancePercent,
                    rorToleranceFraction = rorToleranceFraction as Double,
                    rorToleranceFloorFPerMin = rorToleranceFloorFPerMin as Double,
                    onRoastSaved = { sessionId ->
                        backStack.add(RoastDetail(sessionId))
                    },
                    onViewHistory = {
                        backStack.add(RoastHistory)
                    },
                    onOpenSettings = {
                        backStack.add(Settings)
                    }
                )
            }
            entry<RoastHistory> {
                RoastHistoryScreen(
                    repository = repository,
                    exportService = exportService,
                    onRoastClick = { sessionId ->
                        backStack.add(RoastDetail(sessionId))
                    },
                    onNewRoast = {
                        backStack.removeLastOrNull()
                    }
                )
            }
            entry<RoastDetail> { key ->
                RoastDetailScreen(
                    sessionId = key.sessionId,
                    repository = repository,
                    exportService = exportService,
                    temperatureUnit = temperatureUnit,
                    onBack = {
                        backStack.removeLastOrNull()
                    }
                )
            }
            entry<Settings> {
                SettingsScreen(
                    appPreferences = appPreferences,
                    onBack = {
                        backStack.removeLastOrNull()
                    }
                )
            }
        }
    )
}
