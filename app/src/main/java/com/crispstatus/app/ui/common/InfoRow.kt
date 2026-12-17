package com.crispstatus.app.ui.common

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp

/** A two-line row: a label and its value. Clickable when [onClick] is set. */
@Composable
fun InfoRow(label: String, value: String, onClick: (() -> Unit)? = null) {
    val base = Modifier
        .fillMaxWidth()
        .heightIn(min = 56.dp)
    Column((if (onClick != null) base.clickable(onClick = onClick) else base).padding(vertical = 8.dp)) {
        Text(label, style = MaterialTheme.typography.bodyLarge)
        Text(
            value,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}
