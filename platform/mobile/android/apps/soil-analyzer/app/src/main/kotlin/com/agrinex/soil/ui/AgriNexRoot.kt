package com.agrinex.soil.ui

import android.net.Uri
import androidx.appcompat.app.AppCompatDelegate
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.core.os.LocaleListCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.agrinex.soil.R
import com.agrinex.soil.ui.screens.AnalysisScreen
import com.agrinex.soil.ui.screens.BatchScreen
import com.agrinex.soil.ui.screens.DeviceScreen
import com.agrinex.soil.ui.screens.HistoryScreen
import com.agrinex.soil.ui.screens.HomeScreen
import com.agrinex.soil.ui.screens.NewSampleScreen
import com.agrinex.soil.ui.screens.ReportScreen
import com.agrinex.soil.ui.screens.SampleDetailScreen
import com.agrinex.soil.ui.screens.ScanScreen
import com.agrinex.soil.ui.screens.SettingsScreen
import com.agrinex.soil.ui.screens.SpectrumScreen

object Routes {
    const val HOME = "home"
    const val DEVICE = "device"
    const val HISTORY = "history"
    const val SETTINGS = "settings"
    const val NEW_SAMPLE = "new_sample"
    const val SAMPLE_DETAIL = "sample_detail/{sampleId}"
    const val SCAN = "scan/{sampleId}"
    const val SPECTRUM = "spectrum/{scanId}"
    const val ANALYSIS = "analysis/{sampleId}"
    const val REPORT = "report/{sampleId}"
    const val BATCH = "batch"

    fun sampleDetail(sampleId: String): String = "sample_detail/${Uri.encode(sampleId)}"
    fun scan(sampleId: String): String = "scan/${Uri.encode(sampleId)}"
    fun spectrum(scanId: String): String = "spectrum/${Uri.encode(scanId)}"
    fun analysis(sampleId: String): String = "analysis/${Uri.encode(sampleId)}"
    fun report(sampleId: String): String = "report/${Uri.encode(sampleId)}"
}

private data class TopLevelDestination(
    val route: String,
    val label: Int,
    val icon: ImageVector,
)

private val topLevelDestinations = listOf(
    TopLevelDestination(Routes.HOME, R.string.nav_home, Icons.Filled.Home),
    TopLevelDestination(Routes.DEVICE, R.string.nav_device, Icons.Filled.Build),
    TopLevelDestination(Routes.HISTORY, R.string.nav_history, Icons.AutoMirrored.Filled.List),
    TopLevelDestination(Routes.SETTINGS, R.string.nav_settings, Icons.Filled.Settings),
)

@Composable
fun AgriNexRoot(viewModel: SoilViewModel) {
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    ApplyLanguage(settings.language)

    val navController = rememberNavController()
    val backStackEntry by navController.currentBackStackEntryAsState()
    val destination = backStackEntry?.destination
    val topLevel = topLevelDestinations.any { it.route == destination?.route }

    Scaffold(
        bottomBar = {
            if (topLevel) {
                NavigationBar {
                    topLevelDestinations.forEach { item ->
                        NavigationBarItem(
                            selected = destination?.route == item.route,
                            onClick = {
                                navController.navigate(item.route) {
                                    popUpTo(navController.graph.findStartDestination().id) {
                                        saveState = true
                                    }
                                    launchSingleTop = true
                                    restoreState = true
                                }
                            },
                            icon = {
                                Icon(
                                    imageVector = item.icon,
                                    contentDescription = stringResource(item.label),
                                )
                            },
                            label = { Text(stringResource(item.label)) },
                        )
                    }
                }
            }
        },
    ) { innerPadding ->
        NavHost(
            navController = navController,
            startDestination = Routes.HOME,
            modifier = Modifier.padding(innerPadding).imePadding(),
        ) {
            composable(Routes.HOME) {
                HomeScreen(
                    viewModel = viewModel,
                    onNewSample = { navController.navigate(Routes.NEW_SAMPLE) },
                    onOpenDevice = { navController.navigate(Routes.DEVICE) },
                    onOpenHistory = { navController.navigate(Routes.HISTORY) },
                    onOpenSample = { navController.navigate(Routes.sampleDetail(it)) },
                    onOpenBatch = { navController.navigate(Routes.BATCH) },
                )
            }
            composable(Routes.BATCH) {
                BatchScreen(
                    viewModel = viewModel,
                    onBack = { navController.popBackStack() },
                    onOpenSample = { navController.navigate(Routes.sampleDetail(it)) },
                )
            }
            composable(Routes.DEVICE) {
                DeviceScreen(viewModel)
            }
            composable(Routes.HISTORY) {
                HistoryScreen(
                    viewModel = viewModel,
                    onOpenSample = { navController.navigate(Routes.sampleDetail(it)) },
                    onNewSample = { navController.navigate(Routes.NEW_SAMPLE) },
                )
            }
            composable(Routes.SETTINGS) {
                SettingsScreen(viewModel)
            }
            composable(Routes.NEW_SAMPLE) {
                NewSampleScreen(
                    viewModel = viewModel,
                    onBack = { navController.popBackStack() },
                    onSaved = { sampleId ->
                        navController.navigate(Routes.scan(sampleId)) {
                            popUpTo(Routes.NEW_SAMPLE) { inclusive = true }
                        }
                    },
                )
            }
            composable(
                route = Routes.SAMPLE_DETAIL,
                arguments = listOf(navArgument("sampleId") { type = NavType.StringType }),
            ) { entry ->
                val sampleId = entry.arguments?.getString("sampleId") ?: return@composable
                SampleDetailScreen(
                    viewModel = viewModel,
                    sampleId = sampleId,
                    onBack = { navController.popBackStack() },
                    onNewScan = { navController.navigate(Routes.scan(sampleId)) },
                    onOpenSpectrum = { navController.navigate(Routes.spectrum(it)) },
                    onOpenAnalysis = { navController.navigate(Routes.analysis(sampleId)) },
                    onOpenReport = { navController.navigate(Routes.report(sampleId)) },
                )
            }
            composable(
                route = Routes.SCAN,
                arguments = listOf(navArgument("sampleId") { type = NavType.StringType }),
            ) { entry ->
                val sampleId = entry.arguments?.getString("sampleId") ?: return@composable
                ScanScreen(
                    viewModel = viewModel,
                    sampleId = sampleId,
                    onBack = { navController.popBackStack() },
                    onOpenDevice = { navController.navigate(Routes.DEVICE) },
                    onOpenSpectrum = { scanId ->
                        navController.navigate(Routes.spectrum(scanId))
                    },
                )
            }
            composable(
                route = Routes.SPECTRUM,
                arguments = listOf(navArgument("scanId") { type = NavType.StringType }),
            ) { entry ->
                val scanId = entry.arguments?.getString("scanId") ?: return@composable
                SpectrumScreen(
                    viewModel = viewModel,
                    scanId = scanId,
                    onBack = { navController.popBackStack() },
                )
            }
            composable(
                route = Routes.ANALYSIS,
                arguments = listOf(navArgument("sampleId") { type = NavType.StringType }),
            ) { entry ->
                val sampleId = entry.arguments?.getString("sampleId") ?: return@composable
                AnalysisScreen(
                    viewModel = viewModel,
                    sampleId = sampleId,
                    onBack = { navController.popBackStack() },
                    onOpenReport = { navController.navigate(Routes.report(sampleId)) },
                )
            }
            composable(
                route = Routes.REPORT,
                arguments = listOf(navArgument("sampleId") { type = NavType.StringType }),
            ) { entry ->
                val sampleId = entry.arguments?.getString("sampleId") ?: return@composable
                ReportScreen(
                    viewModel = viewModel,
                    sampleId = sampleId,
                    onBack = { navController.popBackStack() },
                )
            }
        }
    }
}

@Composable
private fun ApplyLanguage(language: String) {
    LaunchedEffect(language) {
        val current = AppCompatDelegate.getApplicationLocales()
            .toLanguageTags()
            .substringBefore(',')
            .substringBefore('-')
        if (current != language) {
            AppCompatDelegate.setApplicationLocales(
                LocaleListCompat.forLanguageTags(language),
            )
        }
    }
}
