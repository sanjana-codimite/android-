package com.crispstatus.app.ui.result

import android.content.ActivityNotFoundException
import android.content.Intent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.crispstatus.app.appContainer
import com.crispstatus.app.data.OutputItem
import com.crispstatus.app.diag.AppLog
import com.crispstatus.app.diag.CrashReporter
import com.crispstatus.app.job.JobState
import com.crispstatus.app.share.ShareTarget
import com.crispstatus.app.ui.common.ErrorCard
import com.crispstatus.app.ui.common.ScreenScaffold
import com.crispstatus.app.ui.common.UiError
import com.crispstatus.app.ui.common.formatDuration
import com.crispstatus.app.ui.common.formatMbps
import com.crispstatus.app.ui.common.formatMegabytes
import kotlinx.coroutines.launch

@Composable
fun ResultScreen(onBack: () -> Unit, onHome: () -> Unit) {
    val container = appContainer()
    val state by container.jobs.state.collectAsStateWithLifecycle()
    val outputs = (state as? JobState.Done)?.outputs
    val context = LocalContext.current
    val snackbar = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    var pickTargetFor by remember { mutableStateOf<List<OutputItem>?>(null) }
    var error by remember { mutableStateOf<UiError?>(null) }

    fun launch(intent: Intent) {
        try {
            context.startActivity(intent)
        } catch (e: ActivityNotFoundException) {
            AppLog.e("Share failed", e)
            error = UiError("No app could open this share.", CrashReporter.errorReport(context, "Share", e))
        }
    }

    fun shareToWhatsApp(items: List<OutputItem>) {
        val targets = container.sharer.installedTargets()
        when (targets.size) {
            0 -> {
                launch(container.sharer.chooserIntent(items))
                scope.launch { snackbar.showSnackbar("WhatsApp isn't installed, so pick an app.") }
            }
            1 -> launch(container.sharer.sendIntent(items, targets.first()))
            else -> pickTargetFor = items
        }
    }

    ScreenScaffold(title = "Result", onBack = onBack, snackbarHostState = snackbar) {
        if (outputs.isNullOrEmpty()) {
            Text("Nothing to show yet.", style = MaterialTheme.typography.bodyLarge)
            Spacer(Modifier.height(16.dp))
            Button(onClick = onHome) { Text("Home") }
        } else {
            Text(
                "WhatsApp opens its chat list: tap My status at the top, then send. " +
                    "Don't crop, draw, add text or music there: any edit makes WhatsApp compress it again.",
                style = MaterialTheme.typography.bodyMedium,
            )
            Spacer(Modifier.height(12.dp))
            Button(onClick = { shareToWhatsApp(outputs) }, modifier = Modifier.fillMaxWidth()) {
                Text(if (outputs.size > 1) "Share all ${outputs.size} to WhatsApp" else "Share to WhatsApp")
            }
            Spacer(Modifier.height(12.dp))
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                outputs.forEach { item -> OutputCard(item, onShare = { shareToWhatsApp(listOf(item)) }) }
            }
            Spacer(Modifier.height(12.dp))
            OutlinedButton(
                onClick = { launch(container.sharer.chooserIntent(outputs)) },
                modifier = Modifier.fillMaxWidth(),
            ) { Text("Share elsewhere") }
            error?.let {
                Spacer(Modifier.height(12.dp))
                ErrorCard(it)
            }
            TextButton(onClick = onHome) { Text("Done") }
        }
    }

    pickTargetFor?.let { items ->
        AlertDialog(
            onDismissRequest = { pickTargetFor = null },
            title = { Text("Share with") },
            text = {
                Column {
                    ShareTarget.entries.forEach { target ->
                        TextButton(onClick = {
                            pickTargetFor = null
                            launch(container.sharer.sendIntent(items, target))
                        }) { Text(target.label) }
                    }
                }
            },
            confirmButton = {},
            dismissButton = { TextButton(onClick = { pickTargetFor = null }) { Text("Cancel") } },
        )
    }
}

@Composable
private fun OutputCard(item: OutputItem, onShare: () -> Unit) {
    Card(Modifier.fillMaxWidth()) {
        Row(Modifier.padding(start = 16.dp, top = 8.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(item.label, style = MaterialTheme.typography.titleMedium)
                val details = listOfNotNull(
                    item.durationMs?.let(::formatDuration),
                    formatMegabytes(item.sizeBytes),
                    item.videoBitrateBps?.let(::formatMbps),
                    "${item.width}×${item.height}",
                )
                Text(details.joinToString(" · "), style = MaterialTheme.typography.bodyMedium)
                if (item.overBudget) {
                    Text(
                        "Bigger than the size budget: WhatsApp may compress it more.",
                        color = MaterialTheme.colorScheme.error,
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
            }
            IconButton(onClick = onShare) { Icon(Icons.Filled.Share, contentDescription = "Share ${item.label}") }
        }
    }
}
