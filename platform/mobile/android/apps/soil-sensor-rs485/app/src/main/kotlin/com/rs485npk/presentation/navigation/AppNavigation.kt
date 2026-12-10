package com.rs485npk.presentation.navigation

import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import com.rs485npk.presentation.screens.charts.ChartScreen
import com.rs485npk.presentation.screens.comparison.ComparisonScreen
import com.rs485npk.presentation.screens.dashboard.DashboardScreen
import com.rs485npk.presentation.screens.history.HistoryScreen
import com.rs485npk.presentation.screens.settings.SettingsScreen
import com.rs485npk.presentation.viewmodel.MainViewModel

sealed class Screen(val route: String) {
    data object Dashboard : Screen("dashboard")
    data object History : Screen("history")
    data object Settings : Screen("settings")
    data object Charts : Screen("charts")
    data object Comparison : Screen("comparison")
}

@Composable
fun AppNavHost(
    navController: NavHostController,
    viewModel: MainViewModel
) {
    val sensors by viewModel.sensorProfiles.collectAsState(initial = emptyList())
    val readings by viewModel.getReadings().collectAsState(initial = emptyList())
    val latestReading by viewModel.latestReading.collectAsState()
    val liveReadings by viewModel.liveReadings.collectAsState(initial = emptyList())

    NavHost(
        navController = navController,
        startDestination = Screen.Dashboard.route
    ) {
        composable(Screen.Dashboard.route) {
            DashboardScreen(
                viewModel = viewModel,
                onNavigateToSettings = { navController.navigate(Screen.Settings.route) },
                onNavigateToCharts = { navController.navigate(Screen.Charts.route) },
                onNavigateToComparison = { navController.navigate(Screen.Comparison.route) },
                onNavigateToHistory = { navController.navigate(Screen.History.route) }
            )
        }

        composable(Screen.History.route) {
            HistoryScreen(
                viewModel = viewModel,
                onNavigateBack = { navController.popBackStack() }
            )
        }

        composable(Screen.Settings.route) {
            SettingsScreen(
                viewModel = viewModel,
                onNavigateBack = { navController.popBackStack() }
            )
        }

        composable(Screen.Charts.route) {
            ChartScreen(
                onNavigateBack = { navController.popBackStack() },
                readings = readings,
                liveReadings = liveReadings,
                sensorNames = sensors.associate { it.id to it.name }
            )
        }

        composable(Screen.Comparison.route) {
            val latestReadings = mutableMapOf<String, com.rs485npk.domain.model.SensorReading>()
            latestReading?.let { reading ->
                if (reading.sensorId == "all") {
                    sensors.forEach { sensor ->
                        val sensorValues = reading.values
                            .filterKeys { it.startsWith("${sensor.id}_") }
                            .mapKeys { it.key.removePrefix("${sensor.id}_") }
                        if (sensorValues.isNotEmpty()) {
                            latestReadings[sensor.id] = com.rs485npk.domain.model.SensorReading(
                                sensorId = sensor.id,
                                sensorName = sensor.name,
                                values = sensorValues
                            )
                        }
                    }
                } else {
                    latestReadings[reading.sensorId] = reading
                }
            }

            ComparisonScreen(
                onNavigateBack = { navController.popBackStack() },
                sensors = sensors,
                latestReadings = latestReadings
            )
        }
    }
}
