package com.crispstatus.app.ui.inspector

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.crispstatus.app.appContainer
import com.crispstatus.app.media.MediaInfo
import com.crispstatus.app.media.MediaKind
import com.crispstatus.app.ui.common.ErrorCard
import com.crispstatus.app.ui.common.InfoRow
import com.crispstatus.app.ui.common.ScreenScaffold
import com.crispstatus.app.ui.common.codecName
import com.crispstatus.app.ui.common.copyToClipboard
import com.crispstatus.app.ui.common.formatDurationPrecise
import com.crispstatus.app.ui.common.formatFps
import com.crispstatus.app.ui.common.formatKbps
import com.crispstatus.app.ui.common.formatMbps
import com.crispstatus.app.ui.common.formatMegabytes
import java.util.Locale

/** [labRowId]: opened from a Quality lab row, to compare its file with WhatsApp's copy. */
@Composable
fun InspectorScreen(onBack: () -> Unit, labRowId: String? = null) {
    val container = appContainer()
    val vm = viewModel { InspectorViewModel(container.probe, container.app) }
    val compareVm = viewModel { CompareViewModel(container, labRowId) }
    val state by vm.state.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val targets = remember { container.sharer.installedTargets() }

    val pickMedia = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        uri?.let(vm::inspect)
    }
    val pickFile = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        uri?.let(vm::inspect)
    }

    ScreenScaffold(title = "Inspector", onBack = onBack) {
        // From the lab, comparing is what the owner came for: show it first.
        if (labRowId != null) CompareSection(compareVm, targets)
        Text(
            "Check any video or photo: codec, size, bitrate and more. Use it to compare files while tuning the settings.",
            style = MaterialTheme.typography.bodyMedium,
        )
        Spacer(Modifier.height(12.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(onClick = {
                pickMedia.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageAndVideo))
            }) { Text("Pick from gallery") }
            OutlinedButton(onClick = { pickFile.launch(arrayOf("video/*", "image/*")) }) { Text("Pick a file") }
        }
        Spacer(Modifier.height(16.dp))
        when (val s = state) {
            InspectorState.Idle -> Unit
            InspectorState.Loading -> CircularProgressIndicator()
            is InspectorState.Failed -> ErrorCard(s.error)
            is InspectorState.Loaded -> {
                val fields = s.info.fields()
                OutlinedButton(onClick = {
                    context.copyToClipboard(fields.joinToString("\n") { (label, value) -> "$label: $value" })
                }) { Text("Copy all") }
                fields.forEach { (label, value) -> InfoRow(label, value) }
            }
        }
        if (labRowId == null) CompareSection(compareVm, targets)
    }
}

private fun MediaInfo.fields(): List<Pair<String, String>> = buildList {
    add("File" to displayName)
    add("Container" to (containerMime ?: "Unknown"))
    add((if (kind == MediaKind.IMAGE) "Format" else "Video codec") to codecName(codecMime))
    videoProfile?.let { add("H.264 profile" to it) }
    add("Stored size" to "$width × $height")
    add("Rotation" to "$rotationDegrees°")
    add("Shown as" to "$displayWidth × $displayHeight")
    if (kind == MediaKind.VIDEO) {
        add("Frame rate" to (fps?.let(::formatFps) ?: "Unknown"))
        add("Video bitrate" to (videoBitrateBps?.let(::formatMbps) ?: "Unknown"))
        add(
            "Audio" to if (audioCodecMime == null) {
                "No audio track"
            } else {
                listOfNotNull(
                    codecName(audioCodecMime),
                    audioBitrateBps?.let(::formatKbps),
                    audioSampleRateHz?.let { String.format(Locale.US, "%.1f kHz", it / 1000.0) },
                    audioChannels?.let { if (it == 1) "mono" else if (it == 2) "stereo" else "$it channels" },
                ).joinToString(", ")
            },
        )
        add("Duration" to (durationMs?.let(::formatDurationPrecise) ?: "Unknown"))
        add("HDR" to if (isHdr == true) "Yes" else "No")
        fastStart?.let { add("Fast start (index first)" to if (it) "Yes" else "No") }
    }
    add("File size" to (sizeBytes?.let { "${formatMegabytes(it)} ($it bytes)" } ?: "Unknown"))
}
