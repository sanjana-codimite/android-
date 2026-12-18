package com.crispstatus.app.ui.lab

import android.content.ActivityNotFoundException
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts.PickVisualMedia
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CircularProgressIndicator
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
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.crispstatus.app.appContainer
import com.crispstatus.app.domain.CopyCompare
import com.crispstatus.app.domain.CopyVerdict
import com.crispstatus.app.domain.LabReport
import com.crispstatus.app.domain.LabRow
import com.crispstatus.app.domain.LabSettings
import com.crispstatus.app.ui.common.ErrorCard
import com.crispstatus.app.ui.common.ScreenScaffold
import com.crispstatus.app.ui.common.SectionTitle
import com.crispstatus.app.ui.common.copyToClipboard
import com.crispstatus.app.ui.common.formatDuration
import com.crispstatus.app.ui.common.shareText
import kotlinx.coroutines.launch

/**
 * Quality lab (CLAUDE.md Phase 8): export one clip at several settings, share each to WhatsApp,
 * then compare WhatsApp's copy in the Inspector to see which setting it re-encodes least.
 */
@Composable
fun LabScreen(
    onBack: () -> Unit,
    onStarted: () -> Unit,
    onOpenSettings: () -> Unit,
    onCompare: (rowId: String) -> Unit,
) {
    val container = appContainer()
    val vm = viewModel { LabViewModel(container) }
    val ui by vm.ui.collectAsStateWithLifecycle()
    val settings by vm.settings.collectAsStateWithLifecycle()
    val plan by vm.plan.collectAsStateWithLifecycle()
    val rows by vm.rows.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val snackbar = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    var confirmClear by remember { mutableStateOf(false) }
    val notify = { message: String -> scope.launch { snackbar.showSnackbar(message) }; Unit }

    val picker = rememberLauncherForActivityResult(PickVisualMedia()) { uri -> uri?.let(vm::load) }
    val pick = { picker.launch(PickVisualMediaRequest(PickVisualMedia.VideoOnly)) }

    ScreenScaffold(title = "Quality lab", onBack = onBack, snackbarHostState = snackbar) {
        Text(
            "Find the setting WhatsApp re-encodes least: export one clip at several settings, share each " +
                "file to WhatsApp, then compare WhatsApp's copy with what you sent.",
            style = MaterialTheme.typography.bodyMedium,
        )

        SectionTitle("1. Export a ladder")
        val info = ui.info
        when {
            ui.loading -> CircularProgressIndicator()
            info == null -> Button(onClick = pick, modifier = Modifier.fillMaxWidth()) { Text("Pick a clip") }
            else -> {
                Text(info.displayName, style = MaterialTheme.typography.titleMedium)
                Text(
                    listOfNotNull(
                        "${info.displayWidth}×${info.displayHeight}",
                        info.durationMs?.let(::formatDuration),
                        if (info.hasAudio) null else "no sound",
                    ).joinToString(" · "),
                    style = MaterialTheme.typography.bodyMedium,
                )
                TextButton(onClick = pick) { Text("Pick a different clip") }
            }
        }
        ui.error?.let { ErrorCard(it, modifier = Modifier.padding(top = 8.dp)) }
        Text(settingsSummary(settings), style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(top = 8.dp))
        TextButton(onClick = onOpenSettings) { Text("Lab settings") }
        plan?.let { current ->
            if (current.variants.isNotEmpty()) {
                Text(current.variants.joinToString("\n") { it.name }, style = MaterialTheme.typography.bodySmall)
            }
            current.skipped.forEach { Text("Skipped: $it", style = MaterialTheme.typography.bodySmall) }
            Spacer(Modifier.height(12.dp))
            Button(
                onClick = { if (vm.export()) onStarted() },
                enabled = current.variants.isNotEmpty(),
                modifier = Modifier.fillMaxWidth(),
            ) { Text("Export ${current.variants.size} files") }
        }

        SectionTitle("2. Share each file, then compare")
        Text(
            "Share a file to WhatsApp, to a chat in HD or to My status. Then tap Compare and pick " +
                "WhatsApp's copy: you see whether WhatsApp re-encoded it.",
            style = MaterialTheme.typography.bodyMedium,
        )
        Spacer(Modifier.height(8.dp))
        if (rows.isEmpty()) {
            Text("No results yet.", style = MaterialTheme.typography.bodyMedium)
        } else {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                rows.forEach { row ->
                    val file = vm.fileOf(row)
                    LabRowCard(
                        row = row,
                        canShare = file != null,
                        onShare = {
                            val shared = file ?: return@LabRowCard
                            try {
                                context.startActivity(container.sharer.chooserIntent(listOf(vm.outputOf(row, shared))))
                            } catch (_: ActivityNotFoundException) {
                                notify("No app can share this file.")
                            }
                        },
                        onCompare = { onCompare(row.id) },
                        onUse = { vm.useSettings(row, notify) },
                    )
                }
            }
            SectionTitle("Results")
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = { context.copyToClipboard(vm.report()) }) { Text("Copy results") }
                OutlinedButton(onClick = { context.shareText(vm.report()) }) { Text("Share results") }
            }
            TextButton(onClick = { confirmClear = true }) { Text("Clear results") }
        }
    }

    if (confirmClear) {
        AlertDialog(
            onDismissRequest = { confirmClear = false },
            title = { Text("Clear all lab results?") },
            text = { Text("The results table is deleted from this phone. Copy it first if you need it.") },
            confirmButton = {
                TextButton(onClick = {
                    confirmClear = false
                    vm.clearResults()
                }) { Text("Clear") }
            },
            dismissButton = { TextButton(onClick = { confirmClear = false }) { Text("Cancel") } },
        )
    }
}

private fun settingsSummary(settings: LabSettings): String = buildString {
    append("${settings.bitratesKbps.joinToString(", ")} kbps, ${settings.clipSeconds} s each")
    if (settings.lengthTestSeconds.isNotEmpty()) {
        append("; ${settings.lengthTestKbps} kbps also at ${settings.lengthTestSeconds.joinToString(", ")} s")
    }
    append(". ${settings.fps} fps")
    if (settings.denoise) append(", light denoise")
    if (settings.exactFrame) append(", exact 720×1280")
    append(".")
}

@Composable
private fun LabRowCard(row: LabRow, canShare: Boolean, onShare: () -> Unit, onCompare: () -> Unit, onUse: () -> Unit) {
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(start = 16.dp, end = 8.dp, top = 12.dp, bottom = 4.dp)) {
            Text(row.name, style = MaterialTheme.typography.titleMedium)
            Text("Sent: ${LabReport.stats(row.sent)}", style = MaterialTheme.typography.bodySmall)
            val copy = row.copy
            if (copy == null) {
                Text("WhatsApp: not compared yet", style = MaterialTheme.typography.bodySmall)
            } else {
                Text("WhatsApp: ${LabReport.stats(copy)}", style = MaterialTheme.typography.bodySmall)
                val comparison = CopyCompare.compare(row.sent, copy)
                Text(
                    comparison.describe(),
                    style = MaterialTheme.typography.bodyMedium,
                    color = if (comparison.verdict == CopyVerdict.REENCODED) {
                        MaterialTheme.colorScheme.error
                    } else {
                        MaterialTheme.colorScheme.primary
                    },
                )
            }
            if (!canShare) {
                Text("File deleted after 24 h: export again to share it.", style = MaterialTheme.typography.bodySmall)
            }
            Row {
                TextButton(onClick = onShare, enabled = canShare) { Text("Share") }
                TextButton(onClick = onCompare) { Text("Compare") }
                TextButton(onClick = onUse) { Text("Use these settings") }
            }
        }
    }
}
