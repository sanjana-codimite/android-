package com.crispstatus.app.ui.common

import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import com.crispstatus.app.diag.CrashReporter
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Shown on launch when the app crashed last time, so the owner can copy or share the report. */
@Composable
fun CrashReportDialog() {
    val context = LocalContext.current
    val report by produceState<String?>(null) {
        value = withContext(Dispatchers.IO) { CrashReporter.pendingReport(context) }
    }
    var dismissed by remember { mutableStateOf(false) }
    val text = report
    if (text == null || dismissed) return

    val close = {
        CrashReporter.clear(context)
        dismissed = true
    }
    AlertDialog(
        onDismissRequest = close,
        title = { Text("The app crashed last time") },
        text = {
            Text(
                text,
                style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                modifier = Modifier
                    .heightIn(max = 320.dp)
                    .verticalScroll(rememberScrollState()),
            )
        },
        confirmButton = {
            Row {
                TextButton(onClick = { context.copyToClipboard(text) }) { Text("Copy report") }
                TextButton(onClick = { context.shareText(text) }) { Text("Share report") }
            }
        },
        dismissButton = { TextButton(onClick = close) { Text("Close") } },
    )
}
