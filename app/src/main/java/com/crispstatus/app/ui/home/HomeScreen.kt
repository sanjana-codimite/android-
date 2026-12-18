package com.crispstatus.app.ui.home

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.crispstatus.app.R
import com.crispstatus.app.ui.common.ScreenScaffold

@Composable
fun HomeScreen(
    onOpenVideo: () -> Unit,
    onOpenPhoto: () -> Unit,
    onOpenInspector: () -> Unit,
    onOpenLab: () -> Unit,
    onOpenTips: () -> Unit,
    onOpenSettings: () -> Unit,
) {
    ScreenScaffold(title = stringResource(R.string.app_name), onBack = null) {
        Text(
            "Get videos and photos ready for your Status before you share them, " +
                "so they stay as sharp as Status allows.",
            style = MaterialTheme.typography.bodyLarge,
        )
        Spacer(Modifier.height(20.dp))
        BigCard(Icons.Filled.PlayArrow, "Video", "Trim, split into parts and share", onOpenVideo)
        Spacer(Modifier.height(12.dp))
        BigCard(Icons.Filled.Star, "Photo", "As a clean photo or a sharp still video", onOpenPhoto)
        Spacer(Modifier.height(24.dp))
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            SmallEntry(Icons.Filled.Info, "Inspector", onOpenInspector)
            SmallEntry(Icons.Filled.Build, "Quality lab", onOpenLab)
            SmallEntry(Icons.Filled.CheckCircle, "Tips", onOpenTips)
            SmallEntry(Icons.Filled.Settings, "Settings", onOpenSettings)
        }
    }
}

@Composable
private fun BigCard(icon: ImageVector, title: String, subtitle: String, onClick: () -> Unit) {
    ElevatedCard(onClick = onClick, modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(24.dp)) {
            Icon(icon, contentDescription = null, modifier = Modifier.size(40.dp), tint = MaterialTheme.colorScheme.primary)
            Spacer(Modifier.height(8.dp))
            Text(title, style = MaterialTheme.typography.headlineSmall)
            Text(subtitle, style = MaterialTheme.typography.bodyMedium)
        }
    }
}

@Composable
private fun SmallEntry(icon: ImageVector, label: String, onClick: () -> Unit) {
    OutlinedButton(onClick = onClick, modifier = Modifier.fillMaxWidth()) {
        Icon(icon, contentDescription = null)
        Text(label, modifier = Modifier.padding(start = 8.dp))
    }
}
