package com.crispstatus.app.ui.result

import android.Manifest
import android.content.ActivityNotFoundException
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.PlayArrow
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
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.crispstatus.app.appContainer
import com.crispstatus.app.data.OutputItem
import com.crispstatus.app.diag.AppLog
import com.crispstatus.app.diag.CrashReporter
import com.crispstatus.app.job.JobState
import com.crispstatus.app.share.ShareTarget
import com.crispstatus.app.ui.common.ErrorCard
import com.crispstatus.app.ui.common.ScreenScaffold
import com.crispstatus.app.ui.common.SectionTitle
import com.crispstatus.app.ui.common.UiError
import com.crispstatus.app.ui.common.formatDuration
import com.crispstatus.app.ui.common.formatMbps
import com.crispstatus.app.ui.common.formatMegabytes
import kotlinx.coroutines.launch

@Composable
fun ResultScreen(onBack: () -> Unit, onHome: () -> Unit, onOpenCloudSettings: () -> Unit) {
    val container = appContainer()
    val state by container.jobs.state.collectAsStateWithLifecycle()
    val cloudReady by container.cloud.ready.collectAsStateWithLifecycle()
    val outputs = (state as? JobState.Done)?.outputs
    val context = LocalContext.current
    val snackbar = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    var pickTargetFor by remember { mutableStateOf<List<OutputItem>?>(null) }
    var previewing by remember { mutableStateOf<OutputItem?>(null) }
    var saving by remember { mutableStateOf(false) }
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

    fun save(items: List<OutputItem>) {
        saving = true
        scope.launch {
            try {
                val folder = container.store.saveToGallery(items)
                snackbar.showSnackbar("Saved ${items.size} file${if (items.size > 1) "s" else ""} to $folder")
            } catch (e: Exception) {
                AppLog.e("Save to gallery failed", e)
                error = UiError(
                    "Couldn't save to the gallery: ${e.message}",
                    CrashReporter.errorReport(context, "Save to gallery", e),
                )
            } finally {
                saving = false
            }
        }
    }

    val storagePermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        val items = outputs
        if (granted && items != null) {
            save(items)
        } else if (!granted) {
            scope.launch { snackbar.showSnackbar("Saving needs the storage permission on this Android version.") }
        }
    }

    fun saveAll(items: List<OutputItem>) {
        val needsPermission = Build.VERSION.SDK_INT < Build.VERSION_CODES.Q &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.WRITE_EXTERNAL_STORAGE) !=
            PackageManager.PERMISSION_GRANTED
        if (needsPermission) storagePermission.launch(Manifest.permission.WRITE_EXTERNAL_STORAGE) else save(items)
    }

    ScreenScaffold(title = "Result", onBack = onBack, snackbarHostState = snackbar) {
        if (outputs.isNullOrEmpty()) {
            Text("Nothing to show yet.", style = MaterialTheme.typography.bodyLarge)
            Spacer(Modifier.height(16.dp))
            Button(onClick = onHome) { Text("Home") }
        } else {
            if (cloudReady) {
                CloudPanel(outputs, onOpenCloudSettings)
                SectionTitle("Or share normally")
            }
            Text(
                "WhatsApp opens its chat list: tap My status at the top, then send. " +
                    "Don't crop, draw, add text or music there: any edit makes WhatsApp compress it again.",
                style = MaterialTheme.typography.bodyMedium,
            )
            Spacer(Modifier.height(12.dp))
            val shareLabel = if (outputs.size > 1) "Share all ${outputs.size} to WhatsApp" else "Share to WhatsApp"
            // With Cloud delivery set up, Send via Cloud is the main button.
            if (cloudReady) {
                OutlinedButton(onClick = { shareToWhatsApp(outputs) }, modifier = Modifier.fillMaxWidth()) { Text(shareLabel) }
            } else {
                Button(onClick = { shareToWhatsApp(outputs) }, modifier = Modifier.fillMaxWidth()) { Text(shareLabel) }
            }
            Spacer(Modifier.height(12.dp))
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                outputs.forEach { item ->
                    OutputCard(
                        item = item,
                        onPlay = { previewing = item },
                        onShare = { shareToWhatsApp(listOf(item)) },
                    )
                }
            }
            Spacer(Modifier.height(12.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = { saveAll(outputs) }, enabled = !saving, modifier = Modifier.weight(1f)) {
                    Text(if (saving) "Saving…" else "Save to gallery")
                }
                OutlinedButton(
                    onClick = { launch(container.sharer.chooserIntent(outputs)) },
                    modifier = Modifier.weight(1f),
                ) { Text("Share elsewhere") }
            }
            error?.let {
                Spacer(Modifier.height(12.dp))
                ErrorCard(it)
            }
            TextButton(onClick = onHome) { Text("Done") }
        }
    }

    previewing?.let { PreviewDialog(it, onDismiss = { previewing = null }) }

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
private fun OutputCard(item: OutputItem, onPlay: () -> Unit, onShare: () -> Unit) {
    val isVideo = item.mimeType.startsWith("video/")
    Card(Modifier.fillMaxWidth()) {
        Row(Modifier.padding(start = 4.dp, top = 8.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onPlay) {
                Icon(Icons.Filled.PlayArrow, contentDescription = if (isVideo) "Play ${item.label}" else "View ${item.label}")
            }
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
