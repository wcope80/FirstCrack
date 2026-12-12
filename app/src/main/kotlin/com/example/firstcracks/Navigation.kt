package com.example.firstcracks

import androidx.compose.runtime.Composable
import androidx.navigation3.runtime.entryProvider
import androidx.navigation3.runtime.rememberNavBackStack
import androidx.navigation3.ui.NavDisplay
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.firstcracks.data.AppPreferences
import com.example.firstcracks.data.RoastRepository
import com.example.firstcracks.data.ExportService
import com.example.firstcracks.ui.roast.ActiveRoastScreen
import com.example.firstcracks.ui.history.RoastHistoryScreen
import com.example.firstcracks.ui.detail.RoastDetailScreen
import com.example.firstcracks.ui.settings.SettingsScreen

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
