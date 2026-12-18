package com.crispstatus.app.ui.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.crispstatus.app.BuildConfig
import com.crispstatus.app.appContainer
import com.crispstatus.app.domain.FrameMode
import com.crispstatus.app.domain.Limits
import com.crispstatus.app.domain.StatusSpec
import com.crispstatus.app.domain.VideoDefaults
import com.crispstatus.app.ui.common.ChoiceRow
import com.crispstatus.app.ui.common.PresetPicker
import com.crispstatus.app.ui.common.SwitchRow
import com.crispstatus.app.ui.common.InfoRow
import com.crispstatus.app.ui.common.ScreenScaffold
import com.crispstatus.app.ui.common.SectionTitle
import kotlinx.coroutines.launch

private const val TAPS_FOR_DEBUG = 5

private val STATUS_FIELDS = listOf(SettingField.MAX_SECONDS, SettingField.SIZE_BUDGET, SettingField.AUDIO_BITRATE)
private val PRESET_FIELDS = listOf(SettingField.SHARP_BITRATE, SettingField.FAST_BITRATE, SettingField.FULL_HD_BITRATE)
private val CUSTOM_FIELDS = listOf(SettingField.CUSTOM_SHORT_SIDE, SettingField.CUSTOM_FPS, SettingField.CUSTOM_BITRATE)

@Composable
fun SettingsScreen(
    onBack: () -> Unit,
    onOpenLabSettings: () -> Unit,
    onOpenCloud: () -> Unit,
    onOpenDebug: () -> Unit,
) {
    val container = appContainer()
    val cloud by container.cloud.settings.collectAsStateWithLifecycle()
    val defaults by container.settings.videoDefaults.collectAsStateWithLifecycle()
    val limits by container.limits.collectAsStateWithLifecycle()
    val lab by container.settings.labSettings.collectAsStateWithLifecycle()
    val vm = viewModel { SettingsViewModel(container.settings) }
    val texts by vm.texts.collectAsStateWithLifecycle()
    val snackbar = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    var versionTaps by remember { mutableIntStateOf(0) }
    val notify = { message: String -> scope.launch { snackbar.showSnackbar(message) }; Unit }

    ScreenScaffold(title = "Settings", onBack = onBack, snackbarHostState = snackbar) {
        Text(
            "Tune these after comparing results on Status. Leave a field empty to use the default. " +
                "New values apply to the next optimize.",
            style = MaterialTheme.typography.bodyMedium,
        )
        val current = texts
        if (current == null) {
            CircularProgressIndicator(Modifier.padding(top = 16.dp))
        } else {
            SectionTitle("Status limits")
            STATUS_FIELDS.forEach { NumberField(it, current, vm::edit) }
            SectionTitle("Preset bitrates")
            PRESET_FIELDS.forEach { NumberField(it, current, vm::edit) }
            SectionTitle("Custom preset")
            CUSTOM_FIELDS.forEach { NumberField(it, current, vm::edit) }
            Spacer(Modifier.height(16.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(
                    onClick = { vm.save { notify("Saved") } },
                    enabled = SettingsForm.parse(current) != null,
                ) { Text("Save") }
                OutlinedButton(onClick = { vm.reset { notify("Back to the defaults") } }) { Text("Reset to defaults") }
            }
        }
        VideoDefaultsSection(defaults, limits) { changed -> scope.launch { container.settings.saveVideoDefaults(changed) } }
        SectionTitle("Quality lab")
        InfoRow(
            label = "Lab ladder settings",
            value = "${lab.bitratesKbps.size} bitrates, ${lab.clipSeconds} s, ${lab.fps} fps" +
                (if (lab.denoise) ", denoise" else "") + (if (lab.exactFrame) ", exact frame" else ""),
            onClick = onOpenLabSettings,
        )
        if (cloud.isComplete) {
            SectionTitle("Cloud delivery")
            InfoRow(
                label = "Cloud delivery",
                value = if (cloud.ready) "On (parts up to ${StatusSpec.CLOUD_MAX_BYTES / 1_000_000} MB)" else "Saved, not tested yet",
                onClick = onOpenCloud,
            )
        } else {
            // Until it's set up, Cloud delivery is only this small link (CLAUDE.md 13).
            Spacer(Modifier.height(12.dp))
            TextButton(onClick = onOpenCloud) { Text("Set up Cloud delivery (optional)") }
        }
        SectionTitle("About")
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

@Composable
private fun NumberField(field: SettingField, texts: Map<SettingField, String>, onEdit: (SettingField, String) -> Unit) {
    val text = texts[field].orEmpty()
    val error = SettingsForm.error(field, text)
    val default = SettingsForm.format(field, SettingsForm.defaultValue(field))
    OutlinedTextField(
        value = text,
        onValueChange = { onEdit(field, it) },
        label = { Text("${field.label} (${field.unit})") },
        placeholder = { Text(default) },
        supportingText = { Text(error ?: "Default $default ${field.unit}") },
        isError = error != null,
        singleLine = true,
        keyboardOptions = KeyboardOptions(
            keyboardType = if (field.decimals) KeyboardType.Decimal else KeyboardType.Number,
        ),
        modifier = Modifier
            .fillMaxWidth()
            .padding(bottom = 4.dp),
    )
}

/** Saved as soon as something changes: these are choices, not numbers to type. */
@Composable
private fun VideoDefaultsSection(defaults: VideoDefaults, limits: Limits, onChange: (VideoDefaults) -> Unit) {
    SectionTitle("New videos start with")
    Text(
        "Saved right away. \"Use these settings\" in the Quality lab fills these in.",
        style = MaterialTheme.typography.bodySmall,
        modifier = Modifier.padding(bottom = 8.dp),
    )
    PresetPicker(limits, defaults.presetId) { onChange(defaults.copy(presetId = it)) }
    Spacer(Modifier.height(8.dp))
    ChoiceRow(FrameMode.entries.map { it to it.label }, defaults.frameMode) { onChange(defaults.copy(frameMode = it)) }
    SwitchRow("Light denoise", "Smooths camera grain a little before encoding.", defaults.denoise) {
        onChange(defaults.copy(denoise = it))
    }
    SwitchRow("Start in Split 30 s", "Each 30 s part gets more bitrate than one long part.", defaults.split30) {
        onChange(defaults.copy(split30 = it))
    }
}
