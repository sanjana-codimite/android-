package com.crispstatus.app.ui.result

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.crispstatus.app.appContainer
import com.crispstatus.app.cloud.CloudAction
import com.crispstatus.app.cloud.CloudSendState
import com.crispstatus.app.data.OutputItem
import com.crispstatus.app.ui.cloud.CloudForm
import com.crispstatus.app.ui.cloud.openCloudChat
import com.crispstatus.app.ui.common.ErrorCard
import com.crispstatus.app.ui.common.KeepScreenOn
import com.crispstatus.app.ui.common.UiError
import kotlin.math.roundToInt

/** "Send via Cloud" on the Result screen (CLAUDE.md 13.5). Shown only when Cloud delivery is set up. */
@Composable
fun CloudPanel(outputs: List<OutputItem>, onOpenCloudSettings: () -> Unit) {
    val container = appContainer()
    val context = LocalContext.current
    val settings by container.cloud.settings.collectAsStateWithLifecycle()
    val sendState by container.cloudSender.state.collectAsStateWithLifecycle()
    // The sender may still hold the state of an earlier result.
    val state = sendState.takeIf { it.files == outputs.map(OutputItem::file) } ?: CloudSendState.Idle
    var chatProblem by remember { mutableStateOf<String?>(null) }
    val openChat = { activate: Boolean ->
        chatProblem = if (context.openCloudChat(container, activate)) null else "Can't open WhatsApp. Is it installed?"
    }
    val sender = container.cloudSender
    val count = outputs.size
    val noun = if (outputs.all { it.mimeType.startsWith("video/") }) "video" else "photo"

    KeepScreenOn(state is CloudSendState.Sending)

    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Send via Cloud", style = MaterialTheme.typography.titleMedium)
            when (state) {
                CloudSendState.Idle -> {
                    Text(
                        "Sends ${if (count > 1) "all $count, in order," else "it"} to your own WhatsApp from your " +
                            "Status number. WhatsApp on this phone doesn't compress it again.",
                        style = MaterialTheme.typography.bodyMedium,
                    )
                    Text(CloudForm.windowText(settings, System.currentTimeMillis()), style = MaterialTheme.typography.bodySmall)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(onClick = { sender.send(outputs) }, modifier = Modifier.weight(1f)) {
                            Text(if (count > 1) "Send all $count via Cloud" else "Send via Cloud")
                        }
                        OutlinedButton(onClick = { openChat(true) }) { Text("Activate") }
                    }
                }
                is CloudSendState.Sending -> {
                    LinearProgressIndicator(progress = { state.overall }, modifier = Modifier.fillMaxWidth())
                    val percent = (state.overall * 100).roundToInt()
                    val item = outputs.getOrNull(state.index)
                    Text(
                        when {
                            state.checking -> "Checking with Meta…"
                            count > 1 && item != null -> "Sending ${item.label} (${state.index + 1} of $count) · $percent%"
                            else -> "Sending · $percent%"
                        },
                        style = MaterialTheme.typography.bodyMedium,
                    )
                    TextButton(onClick = sender::cancel) { Text("Cancel") }
                }
                is CloudSendState.Sent -> {
                    Text(
                        if (count > 1) {
                            "Sent all $count. Open the chat, long-press the first $noun, tap the others in order, " +
                                "then Forward → My status."
                        } else {
                            "Sent. Open the chat, long-press the $noun → Forward → My status."
                        },
                        style = MaterialTheme.typography.bodyLarge,
                    )
                    Text(
                        "Don't crop, trim, draw or add anything in WhatsApp before posting: any edit compresses it again.",
                        style = MaterialTheme.typography.bodyMedium,
                    )
                    Button(onClick = { openChat(false) }, modifier = Modifier.fillMaxWidth()) { Text("Open chat") }
                    Text(
                        "Didn't arrive within a minute? Tap Activate, then try again.",
                        style = MaterialTheme.typography.bodySmall,
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(onClick = { openChat(true) }) { Text("Activate") }
                        OutlinedButton(onClick = { sender.send(outputs) }) { Text("Send again") }
                    }
                }
                is CloudSendState.Failed -> {
                    if (state.sentCount > 0) {
                        Text("${state.sentCount} of $count sent before the error.", style = MaterialTheme.typography.bodyMedium)
                    }
                    ErrorCard(
                        UiError(state.problem.message, state.details),
                        extraAction = when (state.problem.action) {
                            CloudAction.OPEN_CHAT -> {
                                { OutlinedButton(onClick = { openChat(true) }) { Text("Open chat") } }
                            }
                            CloudAction.CLOUD_SETTINGS -> {
                                { OutlinedButton(onClick = onOpenCloudSettings) { Text("Cloud settings") } }
                            }
                            CloudAction.NONE -> null
                        },
                    )
                    val next = outputs.getOrNull(state.sentCount)
                    Button(onClick = { sender.send(outputs, from = state.sentCount) }) {
                        Text(if (state.sentCount > 0 && next != null) "Try again from ${next.label}" else "Try again")
                    }
                }
            }
            chatProblem?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall) }
        }
    }
}
