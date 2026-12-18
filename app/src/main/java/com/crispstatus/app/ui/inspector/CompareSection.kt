package com.crispstatus.app.ui.inspector

import android.content.ActivityNotFoundException
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.crispstatus.app.domain.CopyCompare
import com.crispstatus.app.domain.CopyVerdict
import com.crispstatus.app.domain.FileStats
import com.crispstatus.app.domain.StatusSpec
import com.crispstatus.app.share.ShareTarget
import com.crispstatus.app.ui.common.ErrorCard
import com.crispstatus.app.ui.common.OpenDocumentAt
import com.crispstatus.app.ui.common.SectionTitle
import com.crispstatus.app.ui.common.copyToClipboard
import com.crispstatus.app.ui.common.formatDurationPrecise
import com.crispstatus.app.ui.common.formatFps
import com.crispstatus.app.ui.common.formatKbps
import com.crispstatus.app.ui.common.formatMbps
import com.crispstatus.app.ui.common.formatMegabytes

/**
 * "Compare with WhatsApp's copy" (CLAUDE.md Phase 8): the file you sent next to the copy WhatsApp
 * made of it, and whether WhatsApp re-encoded it.
 */
@Composable
fun CompareSection(vm: CompareViewModel, installedTargets: List<ShareTarget>) {
    val state by vm.state.collectAsStateWithLifecycle()
    val context = LocalContext.current
    var pickerProblem by remember { mutableStateOf<String?>(null) }

    // WhatsApp Business keeps its copies elsewhere; use it only when plain WhatsApp isn't installed.
    val sentDir = if (ShareTarget.WHATSAPP !in installedTargets && ShareTarget.WHATSAPP_BUSINESS in installedTargets) {
        StatusSpec.WHATSAPP_BUSINESS_SENT_VIDEO_DIR
    } else {
        StatusSpec.WHATSAPP_SENT_VIDEO_DIR
    }
    val sentFolder = remember(sentDir) { OpenDocumentAt(OpenDocumentAt.folder(sentDir)) }
    val pickCopy = rememberLauncherForActivityResult(sentFolder) { uri -> uri?.let(vm::pickCopy) }
    val pickCopyAnywhere = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        uri?.let(vm::pickCopy)
    }
    val pickSent = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        uri?.let(vm::pickSent)
    }
    val launch = { start: () -> Unit ->
        pickerProblem = try {
            start()
            null
        } catch (_: ActivityNotFoundException) {
            "This phone has no file picker app, so files can't be opened here."
        }
    }

    SectionTitle("Compare with WhatsApp's copy")
    Text(
        "Did WhatsApp re-encode a file you sent? Pick the file you sent, then the copy WhatsApp made of it.",
        style = MaterialTheme.typography.bodyMedium,
    )
    Text(
        "Sent: " + (state.labRowName?.let { "$it (from the lab)" } ?: state.sent?.name ?: "not picked"),
        style = MaterialTheme.typography.bodyLarge,
        modifier = Modifier.padding(top = 8.dp),
    )
    OutlinedButton(onClick = { launch { pickSent.launch(arrayOf("video/*")) } }) { Text("Pick the sent file") }
    Text(
        "WhatsApp's copy: " + (state.copy?.name ?: "not picked"),
        style = MaterialTheme.typography.bodyLarge,
        modifier = Modifier.padding(top = 8.dp),
    )
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Button(onClick = { launch { pickCopy.launch(arrayOf("video/*")) } }) { Text("Open WhatsApp's Sent folder") }
        OutlinedButton(onClick = { launch { pickCopyAnywhere.launch(arrayOf("video/*")) } }) { Text("Pick anywhere") }
    }
    Text(
        "The picker tries to open $sentDir. If it opens somewhere else or that folder isn't shown, browse " +
            "to it yourself, or save the video from the WhatsApp chat and use Pick anywhere.",
        style = MaterialTheme.typography.bodySmall,
    )
    pickerProblem?.let { Text(it, color = MaterialTheme.colorScheme.error) }
    if (state.busy) CircularProgressIndicator(Modifier.padding(top = 8.dp))
    state.error?.let { ErrorCard(it, modifier = Modifier.padding(top = 8.dp)) }

    val sent = state.sent
    val copy = state.copy
    if (sent != null && copy != null) {
        val comparison = CopyCompare.compare(sent, copy)
        Card(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 12.dp),
            colors = if (comparison.verdict == CopyVerdict.REENCODED) {
                CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer)
            } else {
                CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer)
            },
        ) {
            Text(comparison.describe(), style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(16.dp))
        }
        CompareTable(sent, copy)
        if (state.labRowId != null) {
            Text("Saved to the lab results.", style = MaterialTheme.typography.bodySmall)
        }
        OutlinedButton(onClick = { vm.report()?.let(context::copyToClipboard) }) { Text("Copy comparison") }
    }
}

@Composable
private fun CompareTable(sent: FileStats, copy: FileStats) {
    val rows = listOf(
        "Resolution" to { s: FileStats -> "${s.width}×${s.height}" },
        "Frame rate" to { s: FileStats -> s.fps?.let(::formatFps) ?: "?" },
        "Video bitrate" to { s: FileStats -> s.videoBitrateBps?.let(::formatMbps) ?: "?" },
        "Audio bitrate" to { s: FileStats -> s.audioBitrateBps?.let(::formatKbps) ?: "none" },
        "File size" to { s: FileStats -> formatMegabytes(s.sizeBytes) },
        "Duration" to { s: FileStats -> s.durationMs?.let(::formatDurationPrecise) ?: "?" },
        "Codec" to { s: FileStats -> s.codec ?: "?" },
        "Profile" to { s: FileStats -> s.profile ?: "?" },
    )
    Column(Modifier.padding(vertical = 12.dp)) {
        TableRow("", "Sent", "WhatsApp", header = true)
        rows.forEach { (label, value) ->
            HorizontalDivider()
            TableRow(label, value(sent), value(copy), header = false)
        }
    }
}

@Composable
private fun TableRow(label: String, sent: String, copy: String, header: Boolean) {
    val weight = if (header) FontWeight.Bold else FontWeight.Normal
    Row(Modifier.padding(vertical = 6.dp)) {
        Text(label, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
        Text(sent, style = MaterialTheme.typography.bodyMedium, fontWeight = weight, modifier = Modifier.weight(1.2f))
        Text(copy, style = MaterialTheme.typography.bodyMedium, fontWeight = weight, modifier = Modifier.weight(1.2f))
    }
}
