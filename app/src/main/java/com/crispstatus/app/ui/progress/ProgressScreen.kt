package com.crispstatus.app.ui.progress

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.crispstatus.app.appContainer
import com.crispstatus.app.job.JobState
import com.crispstatus.app.ui.common.ErrorCard
import com.crispstatus.app.ui.common.KeepScreenOn
import com.crispstatus.app.ui.common.ScreenScaffold
import kotlin.math.roundToInt

@Composable
fun ProgressScreen(onFinished: () -> Unit, onLeave: () -> Unit) {
    val jobs = appContainer().jobs
    val state by jobs.state.collectAsStateWithLifecycle()
    var confirmStop by remember { mutableStateOf(false) }
    val running = state is JobState.Running

    LaunchedEffect(state) {
        when (state) {
            is JobState.Done -> onFinished()
            JobState.Cancelled -> {
                jobs.clear()
                onLeave()
            }
            else -> Unit
        }
    }
    KeepScreenOn(running)

    val back = {
        if (running) {
            confirmStop = true
        } else {
            jobs.clear()
            onLeave()
        }
    }
    BackHandler(onBack = back)

    ScreenScaffold(title = (state as? JobState.Running)?.title ?: "Optimizing", onBack = back) {
        when (val s = state) {
            is JobState.Running -> {
                Spacer(Modifier.height(24.dp))
                Text("${(s.overall * 100).roundToInt()}%", style = MaterialTheme.typography.displayMedium)
                Spacer(Modifier.height(12.dp))
                LinearProgressIndicator(progress = { s.overall }, modifier = Modifier.fillMaxWidth())
                Spacer(Modifier.height(12.dp))
                if (s.itemCount > 1) {
                    Text("Part ${s.itemIndex + 1} of ${s.itemCount}", style = MaterialTheme.typography.titleMedium)
                }
                Text(
                    "Keep the app open. The screen stays on until it's done.",
                    style = MaterialTheme.typography.bodyMedium,
                )
                Spacer(Modifier.height(24.dp))
                OutlinedButton(onClick = { jobs.cancel() }, modifier = Modifier.fillMaxWidth()) { Text("Cancel") }
            }
            is JobState.Failed -> {
                ErrorCard(s.error)
                Spacer(Modifier.height(16.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (s.canTryFastLoading) {
                        Button(onClick = { jobs.retryWithFastLoading() }) { Text("Try Fast loading preset") }
                    }
                    OutlinedButton(onClick = back) { Text("Back") }
                }
            }
            else -> Unit
        }
    }

    if (confirmStop) {
        AlertDialog(
            onDismissRequest = { confirmStop = false },
            title = { Text("Stop optimizing?") },
            text = { Text("The files made so far are deleted.") },
            confirmButton = {
                TextButton(onClick = {
                    confirmStop = false
                    jobs.cancel()
                }) { Text("Stop") }
            },
            dismissButton = { TextButton(onClick = { confirmStop = false }) { Text("Keep going") } },
        )
    }
}
