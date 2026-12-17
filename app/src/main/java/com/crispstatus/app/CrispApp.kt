package com.crispstatus.app

import androidx.compose.runtime.Composable
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import com.crispstatus.app.ui.common.CrashReportDialog
import com.crispstatus.app.ui.home.HomeScreen
import com.crispstatus.app.ui.inspector.InspectorScreen
import com.crispstatus.app.ui.photo.PhotoScreen
import com.crispstatus.app.ui.progress.ProgressScreen
import com.crispstatus.app.ui.result.ResultScreen
import com.crispstatus.app.ui.settings.DebugInfoScreen
import com.crispstatus.app.ui.settings.SettingsScreen
import com.crispstatus.app.ui.video.VideoScreen

private object Routes {
    const val HOME = "home"
    const val VIDEO = "video"
    const val PHOTO = "photo"
    const val PROGRESS = "progress"
    const val RESULT = "result"
    const val INSPECTOR = "inspector"
    const val SETTINGS = "settings"
    const val DEBUG = "debug"
}

@Composable
fun CrispApp() {
    val nav = rememberNavController()
    val back: () -> Unit = { nav.popBackStack() }
    val home: () -> Unit = { nav.popBackStack(Routes.HOME, inclusive = false) }
    NavHost(navController = nav, startDestination = Routes.HOME) {
        composable(Routes.HOME) {
            HomeScreen(
                onOpenVideo = { nav.navigate(Routes.VIDEO) },
                onOpenPhoto = { nav.navigate(Routes.PHOTO) },
                onOpenInspector = { nav.navigate(Routes.INSPECTOR) },
                onOpenSettings = { nav.navigate(Routes.SETTINGS) },
            )
        }
        composable(Routes.VIDEO) {
            VideoScreen(onBack = back, onStarted = { nav.navigate(Routes.PROGRESS) })
        }
        composable(Routes.PHOTO) {
            PhotoScreen(onBack = back, onStarted = { nav.navigate(Routes.PROGRESS) })
        }
        composable(Routes.PROGRESS) {
            ProgressScreen(
                onFinished = {
                    nav.navigate(Routes.RESULT) { popUpTo(Routes.PROGRESS) { inclusive = true } }
                },
                onLeave = back,
            )
        }
        composable(Routes.RESULT) { ResultScreen(onBack = back, onHome = home) }
        composable(Routes.INSPECTOR) { InspectorScreen(onBack = back) }
        composable(Routes.SETTINGS) {
            SettingsScreen(onBack = back, onOpenDebug = { nav.navigate(Routes.DEBUG) })
        }
        composable(Routes.DEBUG) { DebugInfoScreen(onBack = back) }
    }
    CrashReportDialog()
}
