package com.crispstatus.app.ui.tips

import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.crispstatus.app.ui.common.ScreenScaffold

private val TIPS = listOf(
    "Pick the original video from your camera, not one you downloaded from WhatsApp or another app.",
    "After sharing to WhatsApp, don't crop, draw, add text or add music in WhatsApp's editor. " +
        "Any edit makes WhatsApp re-encode the video.",
    "Record in 1080p at 30 fps with good light. Dark, grainy video always loses more quality.",
    "Long video? Split into parts keeps each part sharper than one long 90-second part.",
    "Photos look sharpest using Photo as video (Still video).",
    "Optional trick: send the optimized file to your own chat in HD, then forward it to My status. " +
        "(Unofficial; results vary.)",
)

@Composable
fun TipsScreen(onBack: () -> Unit) {
    ScreenScaffold(title = "Tips", onBack = onBack) {
        TIPS.forEach { tip ->
            Row(Modifier.padding(vertical = 8.dp)) {
                Text("•", style = MaterialTheme.typography.bodyLarge, modifier = Modifier.padding(end = 12.dp))
                Text(tip, style = MaterialTheme.typography.bodyLarge)
            }
        }
    }
}
