package com.crispstatus.app.ui.video

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts.PickVisualMedia
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.RangeSlider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.crispstatus.app.appContainer
import com.crispstatus.app.domain.FrameMode
import com.crispstatus.app.domain.Limits
import com.crispstatus.app.domain.Preset
import com.crispstatus.app.domain.PresetId
import com.crispstatus.app.domain.SplitPlan
import com.crispstatus.app.domain.StatusSpec
import com.crispstatus.app.media.MediaInfo
import com.crispstatus.app.ui.common.ChoiceRow
import com.crispstatus.app.ui.common.ErrorCard
import com.crispstatus.app.ui.common.ScreenScaffold
import com.crispstatus.app.ui.common.SectionTitle
import com.crispstatus.app.ui.common.VideoPreview
import com.crispstatus.app.ui.common.formatDuration
import com.crispstatus.app.ui.common.formatDurationPrecise
import com.crispstatus.app.ui.common.formatFps
import com.crispstatus.app.ui.common.formatMbps
import com.crispstatus.app.ui.common.formatMegabytes
import kotlin.math.roundToLong

private const val SLIDER_STEP_MS = 100L

@Composable
fun VideoScreen(onBack: () -> Unit, onStarted: () -> Unit) {
    val container = appContainer()
    val vm = viewModel { VideoViewModel(container) }
    val ui by vm.ui.collectAsStateWithLifecycle()
    val estimate by vm.estimate.collectAsStateWithLifecycle()
    val limits by vm.limits.collectAsStateWithLifecycle()
    val cloudReady by container.cloud.ready.collectAsStateWithLifecycle()

    val picker = rememberLauncherForActivityResult(PickVisualMedia()) { uri -> uri?.let(vm::load) }
    val pick = { picker.launch(PickVisualMediaRequest(PickVisualMedia.VideoOnly)) }
    LaunchedEffect(Unit) { container.inbox.takeVideo()?.let(vm::load) }

    ScreenScaffold(title = "Video", onBack = onBack) {
        val info = ui.info
        val uri = ui.uri
        when {
            ui.loading -> CircularProgressIndicator()
            info == null || uri == null -> {
                Text(
                    "Pick the original video from your camera. A video you downloaded from a chat app " +
                        "has already lost quality.",
                    style = MaterialTheme.typography.bodyLarge,
                )
                Spacer(Modifier.height(16.dp))
                Button(onClick = pick, modifier = Modifier.fillMaxWidth()) { Text("Pick a video") }
                ui.error?.let {
                    Spacer(Modifier.height(16.dp))
                    ErrorCard(it)
                }
            }
            else -> {
                VideoPreview(
                    uri = uri,
                    seekToMs = ui.previewMs,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(240.dp)
                        .background(Color.Black),
                )
                Spacer(Modifier.height(8.dp))
                SourceSummary(info)
                TrimSection(ui, info, estimate, limits, vm)
                ModeSection(ui, limits, vm)
                SectionTitle("Frame")
                ChoiceRow(
                    options = listOf(FrameMode.KEEP_SHAPE to "Keep shape", FrameMode.FIT_9_16 to "Fit 9:16"),
                    selected = ui.frameMode,
                    onSelect = vm::setFrameMode,
                )
                SectionTitle("Quality")
                PresetPicker(limits, ui.presetId, vm::setPreset)
                Spacer(Modifier.height(16.dp))
                estimate?.let { EstimateCard(it, cloudReady) }
                Spacer(Modifier.height(16.dp))
                Button(
                    onClick = { if (vm.optimize()) onStarted() },
                    enabled = estimate?.plan is SplitPlan.Parts,
                    modifier = Modifier.fillMaxWidth(),
                ) { Text("Optimize") }
                TextButton(onClick = pick) { Text("Pick a different video") }
            }
        }
    }
}

@Composable
private fun SourceSummary(info: MediaInfo) {
    Text(info.displayName, style = MaterialTheme.typography.titleMedium)
    val details = listOfNotNull(
        "${info.displayWidth}×${info.displayHeight}",
        info.fps?.let(::formatFps),
        info.durationMs?.let(::formatDuration),
        info.videoBitrateBps?.let(::formatMbps),
        if (info.isHdr == true) "HDR (converted to normal colours)" else null,
        if (!info.hasAudio) "no sound" else null,
    )
    Text(details.joinToString(" · "), style = MaterialTheme.typography.bodyMedium)
}

// The value-based RangeSlider is deprecated in Material 3 1.5 in favour of RangeSliderState, but it
// still works and keeps the trim range in the ViewModel as the single source of truth.
@Suppress("DEPRECATION")
@Composable
private fun TrimSection(ui: VideoUiState, info: MediaInfo, estimate: VideoEstimate?, limits: Limits, vm: VideoViewModel) {
    val durationMs = info.durationMs ?: return
    SectionTitle("Trim")
    RangeSlider(
        value = ui.startMs.toFloat()..ui.endMs.toFloat(),
        onValueChange = { range ->
            fun snap(v: Float) = (v / SLIDER_STEP_MS).roundToLong() * SLIDER_STEP_MS
            vm.setRange(snap(range.start), snap(range.endInclusive).coerceAtMost(durationMs))
        },
        valueRange = 0f..durationMs.toFloat(),
    )
    val tooLong = estimate?.plan is SplitPlan.TooLong
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        Text("Start ${formatDurationPrecise(ui.startMs)}", style = MaterialTheme.typography.bodyMedium)
        Text(
            "Length ${formatDurationPrecise(ui.endMs - ui.startMs)}",
            style = MaterialTheme.typography.bodyMedium,
            color = if (tooLong) MaterialTheme.colorScheme.error else Color.Unspecified,
        )
        Text("End ${formatDurationPrecise(ui.endMs)}", style = MaterialTheme.typography.bodyMedium)
    }
    if (tooLong) {
        Text(
            "Longer than one status (${limits.maxStatusSeconds} s). Trim it or choose Split into parts.",
            color = MaterialTheme.colorScheme.error,
            style = MaterialTheme.typography.bodyMedium,
        )
        TextButton(onClick = vm::trimToStatusLength) { Text("Keep the first ${limits.maxStatusSeconds} s") }
    }
    if (estimate?.plan is SplitPlan.Empty) {
        Text("Pick a longer range.", color = MaterialTheme.colorScheme.error)
    }
}

@Composable
private fun ModeSection(ui: VideoUiState, limits: Limits, vm: VideoViewModel) {
    SectionTitle("Mode")
    ChoiceRow(
        options = listOf(false to "Full length", true to "Split into parts"),
        selected = ui.split,
        onSelect = vm::setSplit,
    )
    if (ui.split) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(top = 8.dp)) {
            limits.splitOptionsSeconds.forEach { seconds ->
                FilterChip(
                    selected = ui.segmentSeconds == seconds ||
                        (ui.segmentSeconds !in limits.splitOptionsSeconds && seconds == limits.splitOptionsSeconds.last()),
                    onClick = { vm.setSegmentSeconds(seconds) },
                    label = { Text("$seconds s") },
                )
            }
        }
    }
}

@Composable
private fun PresetPicker(limits: Limits, selected: PresetId, onSelect: (PresetId) -> Unit) {
    var open by remember { mutableStateOf(false) }
    val current = limits.preset(selected)
    Box {
        OutlinedButton(onClick = { open = true }, modifier = Modifier.fillMaxWidth()) {
            PresetText(current, Modifier.fillMaxWidth())
        }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            limits.presets.forEach { preset ->
                DropdownMenuItem(
                    text = { PresetText(preset) },
                    onClick = {
                        onSelect(preset.id)
                        open = false
                    },
                )
            }
        }
    }
}

@Composable
private fun PresetText(preset: Preset, modifier: Modifier = Modifier) {
    Column(modifier.padding(vertical = 4.dp)) {
        Text(preset.label, style = MaterialTheme.typography.titleSmall)
        Text(
            "${preset.shortSidePx}p, up to ${formatMbps(preset.maxVideoBps)}, ${preset.maxFps} fps. ${preset.note}",
            style = MaterialTheme.typography.bodySmall,
        )
    }
}

@Composable
private fun EstimateCard(estimate: VideoEstimate, cloudReady: Boolean) {
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            when (val plan = estimate.plan) {
                is SplitPlan.Parts -> {
                    val bitrate = estimate.bitrate
                    val count = plan.parts.size
                    val each = if (count > 1) " each" else ""
                    Text(
                        "$count part${if (count > 1) "s" else ""} · ~${formatMegabytes(bitrate?.estimatedBytes ?: 0)}$each · " +
                            formatMbps(bitrate?.videoBps ?: 0),
                        style = MaterialTheme.typography.titleMedium,
                    )
                    Text("Output ${estimate.frame}, H.264, up to ${estimate.preset.maxFps} fps", style = MaterialTheme.typography.bodyMedium)
                    bitrate?.warning?.let { Text(it, color = MaterialTheme.colorScheme.error) }
                    if (cloudReady) {
                        Text(
                            "Cloud delivery: up to ${StatusSpec.CLOUD_MAX_BYTES / 1_000_000} MB per part, so " +
                                "${StatusSpec.CLOUD_DEFAULT_SPLIT_SECONDS} s parts look sharpest.",
                            style = MaterialTheme.typography.bodySmall,
                        )
                    }
                }
                is SplitPlan.TooLong -> Text("Too long for one status", color = MaterialTheme.colorScheme.error)
                SplitPlan.Empty -> Text("Nothing selected")
            }
        }
    }
}
