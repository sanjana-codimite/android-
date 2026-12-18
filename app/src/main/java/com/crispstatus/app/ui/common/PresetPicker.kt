package com.crispstatus.app.ui.common

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.crispstatus.app.domain.Limits
import com.crispstatus.app.domain.Preset
import com.crispstatus.app.domain.PresetId

/** The quality preset dropdown (Video screen and Settings). */
@Composable
fun PresetPicker(limits: Limits, selected: PresetId, onSelect: (PresetId) -> Unit) {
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
