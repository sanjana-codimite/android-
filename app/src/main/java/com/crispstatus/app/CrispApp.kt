package com.crispstatus.app

import androidx.compose.runtime.Composable
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import com.crispstatus.app.ui.common.CrashReportDialog
import com.crispstatus.app.ui.home.HomeScreen
import com.crispstatus.app.ui.inspector.InspectorScreen
import com.crispstatus.app.ui.settings.DebugInfoScreen
import com.crispstatus.app.ui.settings.SettingsScreen

private object Routes {
    const val HOME = "home"
    const val INSPECTOR = "inspector"
    const val SETTINGS = "settings"
    const val DEBUG = "debug"
}

@Composable
fun CrispApp() {
    val nav = rememberNavController()
    val back: () -> Unit = { nav.popBackStack() }
    NavHost(navController = nav, startDestination = Routes.HOME) {
        composable(Routes.HOME) {
            HomeScreen(
                onOpenInspector = { nav.navigate(Routes.INSPECTOR) },
                onOpenSettings = { nav.navigate(Routes.SETTINGS) },
            )
        }
        composable(Routes.INSPECTOR) { InspectorScreen(onBack = back) }
        composable(Routes.SETTINGS) {
            SettingsScreen(onBack = back, onOpenDebug = { nav.navigate(Routes.DEBUG) })
        }
        composable(Routes.DEBUG) { DebugInfoScreen(onBack = back) }
    }
    CrashReportDialog()
}
