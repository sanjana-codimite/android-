package com.crispstatus.app.ui.lab

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.crispstatus.app.appContainer
import com.crispstatus.app.domain.LabSettings
import com.crispstatus.app.domain.StatusSpec
import com.crispstatus.app.ui.common.ChoiceRow
import com.crispstatus.app.ui.common.ScreenScaffold
import com.crispstatus.app.ui.common.SectionTitle
import com.crispstatus.app.ui.common.SwitchRow
import kotlinx.coroutines.launch

/** Settings → Quality lab: what the ladder export makes (CLAUDE.md Phase 8). */
@Composable
fun LabSettingsScreen(onBack: () -> Unit) {
    val repo = appContainer().settings
    val saved by repo.labSettings.collectAsStateWithLifecycle()
    val snackbar = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    // Edited copy; follows the stored settings until the owner starts typing, and after Save or Reset.
    var form by remember { mutableStateOf(saved) }
    var texts by remember { mutableStateOf(LabSettingsForm.texts(saved)) }
    var edited by remember { mutableStateOf(false) }
    LaunchedEffect(saved) {
        if (!edited) {
            form = saved
            texts = LabSettingsForm.texts(saved)
        }
    }
    val parsed = LabSettingsForm.parse(texts, form)

    ScreenScaffold(title = "Quality lab settings", onBack = onBack, snackbarHostState = snackbar) {
        Text(
            "What the ladder export makes from one clip. Every file is H.264 Main without B-frames, " +
                "AAC-LC 44.1 kHz stereo ${StatusSpec.LAB_AUDIO_BPS / 1000} kbps, fast start, " +
                "${StatusSpec.LAB_SHORT_SIDE_PX}p.",
            style = MaterialTheme.typography.bodyMedium,
        )
        SectionTitle("Ladder")
        LabField.entries.forEach { field ->
            val text = texts[field].orEmpty()
            val error = LabSettingsForm.error(field, text)
            OutlinedTextField(
                value = text,
                onValueChange = {
                    edited = true
                    texts = texts + (field to it)
                },
                label = { Text(field.label) },
                supportingText = { Text(error ?: field.hint) },
                isError = error != null,
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Text),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 4.dp),
            )
        }
        SectionTitle("Pre-processing (A/B test these)")
        Text("Frame rate", style = MaterialTheme.typography.bodyLarge)
        ChoiceRow(StatusSpec.LAB_FPS_OPTIONS.map { it to "$it fps" }, form.fps) {
            edited = true
            form = form.copy(fps = it)
        }
        SwitchRow("Light denoise", "Smooths camera grain a little before encoding.", form.denoise) {
            edited = true
            form = form.copy(denoise = it)
        }
        SwitchRow(
            "Exact 720×1280",
            "Always exactly 720×1280 (or 1280×720), with black bars if the shape differs, so WhatsApp has nothing to scale.",
            form.exactFrame,
        ) {
            edited = true
            form = form.copy(exactFrame = it)
        }
        Spacer(Modifier.height(16.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(
                onClick = {
                    val settings = parsed ?: return@Button
                    scope.launch {
                        repo.saveLabSettings(settings)
                        edited = false
                        snackbar.showSnackbar("Saved")
                    }
                },
                enabled = parsed != null,
            ) { Text("Save") }
            OutlinedButton(onClick = {
                scope.launch {
                    repo.resetLabSettings()
                    edited = false
                    form = LabSettings()
                    texts = LabSettingsForm.texts(LabSettings())
                    snackbar.showSnackbar("Back to the defaults")
                }
            }) { Text("Reset to defaults") }
        }
    }
}
