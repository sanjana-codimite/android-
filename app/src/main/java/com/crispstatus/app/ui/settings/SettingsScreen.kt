package com.crispstatus.app.ui.settings

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import com.crispstatus.app.BuildConfig
import com.crispstatus.app.ui.common.InfoRow
import com.crispstatus.app.ui.common.ScreenScaffold

private const val TAPS_FOR_DEBUG = 5

@Composable
fun SettingsScreen(onBack: () -> Unit, onOpenDebug: () -> Unit) {
    var versionTaps by remember { mutableIntStateOf(0) }
    ScreenScaffold(title = "Settings", onBack = onBack) {
        InfoRow(
            label = "Version",
            value = "${BuildConfig.VERSION_NAME} (build ${BuildConfig.VERSION_CODE})",
            onClick = {
                versionTaps++
                if (versionTaps >= TAPS_FOR_DEBUG) {
                    versionTaps = 0
                    onOpenDebug()
                }
            },
        )
    }
}
