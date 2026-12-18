package com.crispstatus.app

import android.net.Uri
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.crispstatus.app.ui.cloud.CloudSettingsScreen
import com.crispstatus.app.ui.common.CrashReportDialog
import com.crispstatus.app.ui.home.HomeScreen
import com.crispstatus.app.ui.inspector.InspectorScreen
import com.crispstatus.app.ui.lab.LabScreen
import com.crispstatus.app.ui.lab.LabSettingsScreen
import com.crispstatus.app.ui.photo.PhotoScreen
import com.crispstatus.app.ui.progress.ProgressScreen
import com.crispstatus.app.ui.result.ResultScreen
import com.crispstatus.app.ui.settings.DebugInfoScreen
import com.crispstatus.app.ui.settings.SettingsScreen
import com.crispstatus.app.ui.tips.TipsScreen
import com.crispstatus.app.ui.video.VideoScreen

private object Routes {
    const val HOME = "home"
    const val VIDEO = "video"
    const val PHOTO = "photo"
    const val PROGRESS = "progress"
    const val RESULT = "result"
    const val INSPECTOR = "inspector"
    const val TIPS = "tips"
    const val SETTINGS = "settings"
    const val DEBUG = "debug"
    const val CLOUD = "cloud"
    const val LAB = "lab"
    const val LAB_SETTINGS = "labSettings"
    const val LAB_ROW_ARG = "labRow"
    const val INSPECTOR_FOR_LAB_ROW = "$INSPECTOR?$LAB_ROW_ARG={$LAB_ROW_ARG}"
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
                onOpenLab = { nav.navigate(Routes.LAB) },
                onOpenTips = { nav.navigate(Routes.TIPS) },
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
        composable(Routes.RESULT) {
            ResultScreen(onBack = back, onHome = home, onOpenCloudSettings = { nav.navigate(Routes.CLOUD) })
        }
        composable(
            Routes.INSPECTOR_FOR_LAB_ROW,
            arguments = listOf(
                navArgument(Routes.LAB_ROW_ARG) {
                    type = NavType.StringType
                    nullable = true
                    defaultValue = null
                },
            ),
        ) { entry ->
            InspectorScreen(onBack = back, labRowId = entry.arguments?.getString(Routes.LAB_ROW_ARG))
        }
        composable(Routes.LAB) {
            LabScreen(
                onBack = back,
                onStarted = { nav.navigate(Routes.PROGRESS) },
                onOpenSettings = { nav.navigate(Routes.LAB_SETTINGS) },
                onCompare = { rowId -> nav.navigate("${Routes.INSPECTOR}?${Routes.LAB_ROW_ARG}=${Uri.encode(rowId)}") },
            )
        }
        composable(Routes.LAB_SETTINGS) { LabSettingsScreen(onBack = back) }
        composable(Routes.TIPS) { TipsScreen(onBack = back) }
        composable(Routes.SETTINGS) {
            SettingsScreen(
                onBack = back,
                onOpenLabSettings = { nav.navigate(Routes.LAB_SETTINGS) },
                onOpenCloud = { nav.navigate(Routes.CLOUD) },
                onOpenDebug = { nav.navigate(Routes.DEBUG) },
            )
        }
        composable(Routes.DEBUG) { DebugInfoScreen(onBack = back) }
        composable(Routes.CLOUD) { CloudSettingsScreen(onBack = back) }
    }

    // Media shared into the app opens the Video or Photo screen, which then takes it from the inbox.
    val incoming by appContainer().inbox.pending.collectAsStateWithLifecycle()
    LaunchedEffect(incoming) {
        val media = incoming ?: return@LaunchedEffect
        nav.navigate(if (media.video != null) Routes.VIDEO else Routes.PHOTO) { popUpTo(Routes.HOME) }
    }

    CrashReportDialog()
}
