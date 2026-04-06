package com.sump.app.ui

import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController

enum class SumpScreen(val route: String, val title: String) {
    HOME("home", "Dashboard"),
    RUN("run", "Run Benchmark"),
    RESULTS("results", "Results"),
    SETTINGS("settings", "Settings")
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SumpApp() {
    val navController = rememberNavController()
    val currentBackStack by navController.currentBackStackEntryAsState()
    val currentRoute = currentBackStack?.destination?.route ?: SumpScreen.HOME.route

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        "SUMP",
                        style = MaterialTheme.typography.titleLarge
                    )
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.surface
                )
            )
        },
        bottomBar = {
            NavigationBar {
                NavigationBarItem(
                    selected = currentRoute == SumpScreen.HOME.route,
                    onClick = { navController.navigate(SumpScreen.HOME.route) },
                    icon = { Icon(Icons.Default.Home, contentDescription = "Dashboard") },
                    label = { Text("Dashboard") }
                )
                NavigationBarItem(
                    selected = currentRoute == SumpScreen.RUN.route,
                    onClick = { navController.navigate(SumpScreen.RUN.route) },
                    icon = { Icon(Icons.Default.PlayArrow, contentDescription = "Run") },
                    label = { Text("Run") }
                )
                NavigationBarItem(
                    selected = currentRoute == SumpScreen.RESULTS.route,
                    onClick = { navController.navigate(SumpScreen.RESULTS.route) },
                    icon = { Icon(Icons.Default.Assessment, contentDescription = "Results") },
                    label = { Text("Results") }
                )
                NavigationBarItem(
                    selected = currentRoute == SumpScreen.SETTINGS.route,
                    onClick = { navController.navigate(SumpScreen.SETTINGS.route) },
                    icon = { Icon(Icons.Default.Settings, contentDescription = "Settings") },
                    label = { Text("Settings") }
                )
            }
        }
    ) { paddingValues ->
        NavHost(
            navController = navController,
            startDestination = SumpScreen.HOME.route,
            modifier = Modifier.padding(paddingValues)
        ) {
            composable(SumpScreen.HOME.route) { DashboardScreen() }
            composable(SumpScreen.RUN.route) { RunBenchmarkScreen() }
            composable(SumpScreen.RESULTS.route) { ResultsScreen() }
            composable(SumpScreen.SETTINGS.route) { SettingsScreen() }
        }
    }
}
