package com.crispstatus.app.ui.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import com.crispstatus.app.diag.AppLog
import com.crispstatus.app.diag.CrashReporter
import com.crispstatus.app.ui.common.ScreenScaffold
import com.crispstatus.app.ui.common.copyToClipboard

/** Hidden screen (Settings → tap the version 5 times): device info and the last 200 log lines. */
@Composable
fun DebugInfoScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val text = remember {
        CrashReporter.deviceSummary(context) + "\n\n" + AppLog.lines().joinToString("\n")
    }
    ScreenScaffold(title = "Debug info", onBack = onBack) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(onClick = { context.copyToClipboard(text) }) { Text("Copy") }
            // Lets the owner check the crash-report dialog on a real phone.
            OutlinedButton(onClick = { throw RuntimeException("Test crash from Debug info") }) {
                Text("Test crash")
            }
        }
        Spacer(Modifier.height(12.dp))
        Text(text, style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace))
    }
}
