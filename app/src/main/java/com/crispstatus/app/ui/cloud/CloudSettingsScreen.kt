package com.crispstatus.app.ui.cloud

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedSecureTextField
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.crispstatus.app.appContainer
import com.crispstatus.app.cloud.CloudAction
import com.crispstatus.app.cloud.CloudSettings
import com.crispstatus.app.ui.common.ErrorCard
import com.crispstatus.app.ui.common.InfoRow
import com.crispstatus.app.ui.common.ScreenScaffold
import com.crispstatus.app.ui.common.SectionTitle
import com.crispstatus.app.ui.common.UiError
import kotlinx.coroutines.launch

private val SETUP_STEPS = listOf(
    "On developers.facebook.com, create a Meta developer account and an app with the WhatsApp product.",
    "Meta gives the app a free test business number. On API Setup, copy its Phone number ID. " +
        "Don't register the test number yourself: Meta has done it.",
    "On API Setup, add your own WhatsApp number as a recipient (\"To\").",
    "Create a permanent access token: Business settings → System users → add a system user → assign " +
        "the app → generate a token with whatsapp_business_messaging and whatsapp_business_management. " +
        "(The temporary token on API Setup expires after about 24 hours.)",
    "Meta blocks sending until the business portfolio is complete: in Business settings, fill in the " +
        "business info (legal name, country, website), start business verification, and add a payment " +
        "method to the WhatsApp account. Test connection shows which of these Meta still wants.",
    "Fill in the fields above and tap Save. Tap Activate and send the message in WhatsApp, then come " +
        "back and tap Test connection. When the test message arrives, tap \"Yes, it arrived\".",
)

@Composable
fun CloudSettingsScreen(onBack: () -> Unit) {
    val container = appContainer()
    val vm = viewModel { CloudSettingsViewModel(container) }
    val texts by vm.texts.collectAsStateWithLifecycle()
    val settings by vm.settings.collectAsStateWithLifecycle()
    val test by vm.test.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val snackbar = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    var confirmRemove by remember { mutableStateOf(false) }
    val notify = { message: String -> scope.launch { snackbar.showSnackbar(message) }; Unit }
    val openChat = { number: String ->
        if (!context.openCloudChat(container, activate = true, number = number)) {
            notify("Can't open the chat. Check the Status number and that WhatsApp is installed.")
        }
    }
    // Saves what's typed first, so the chat opens with the number on the screen.
    val activate = {
        if (vm.canSave()) vm.save { openChat(it.businessNumber) } else openChat(settings.businessNumber)
    }

    ScreenScaffold(title = "Cloud delivery", onBack = onBack, snackbarHostState = snackbar) {
        Text(
            "Optional. Sends your optimized files to your own WhatsApp through Meta's official WhatsApp " +
                "Cloud API, from a free test number. WhatsApp on your phone then doesn't compress them " +
                "again: you forward the received video to My status.",
            style = MaterialTheme.typography.bodyMedium,
        )
        Spacer(Modifier.height(12.dp))
        WarningCard()
        InfoRow("Status", statusText(settings))

        val current = texts
        if (current == null) {
            CircularProgressIndicator(Modifier.padding(top = 16.dp))
        } else {
            SectionTitle("Your Meta details")
            CloudField.entries.forEach { field ->
                CloudTextField(field, current[field].orEmpty(), settings.hasToken, vm::edit)
            }
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = { vm.save { notify("Saved") } }, enabled = vm.canSave()) { Text("Save") }
                Button(
                    onClick = vm::testConnection,
                    enabled = vm.canSave() && test != CloudTestState.Running,
                ) { Text("Test connection") }
            }
            TestResult(test, onActivate = activate, onArrived = vm::confirmArrived)
        }

        SectionTitle("24-hour window")
        Text(
            "Meta only lets the test number send to you within 24 hours of your last message to it. " +
                "Activate opens that chat with \"Start\" typed in: send it.",
            style = MaterialTheme.typography.bodyMedium,
        )
        Text(CloudForm.windowText(settings, System.currentTimeMillis()), style = MaterialTheme.typography.bodyMedium)
        Spacer(Modifier.height(8.dp))
        OutlinedButton(onClick = activate, enabled = settings.businessNumber.isNotEmpty() || vm.canSave()) {
            Text("Activate")
        }

        SectionTitle("How to set up")
        SETUP_STEPS.forEachIndexed { index, step ->
            Text("${index + 1}. $step", style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(bottom = 6.dp))
        }
        Text(
            "The same steps, with more detail: docs/cloud-setup.md in the repo.",
            style = MaterialTheme.typography.bodySmall,
        )

        if (settings.hasToken || settings.phoneNumberId.isNotEmpty()) {
            Spacer(Modifier.height(16.dp))
            TextButton(onClick = { confirmRemove = true }) { Text("Remove Cloud settings") }
        }
    }

    if (confirmRemove) {
        AlertDialog(
            onDismissRequest = { confirmRemove = false },
            title = { Text("Remove Cloud settings?") },
            text = { Text("The token and numbers are deleted from this phone. Normal sharing keeps working.") },
            confirmButton = {
                TextButton(onClick = {
                    confirmRemove = false
                    vm.remove { notify("Cloud settings removed") }
                }) { Text("Remove") }
            },
            dismissButton = { TextButton(onClick = { confirmRemove = false }) { Text("Cancel") } },
        )
    }
}

private fun statusText(settings: CloudSettings): String = when {
    settings.ready -> "On: Send via Cloud shows on the Result screen"
    settings.isComplete -> "Saved. Tap Test connection, then confirm that the test message arrived."
    else -> "Not set up. Normal sharing works as usual."
}

@Composable
private fun WarningCard() {
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.tertiaryContainer,
            contentColor = MaterialTheme.colorScheme.onTertiaryContainer,
        ),
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text("Don't share this APK after entering your token.", style = MaterialTheme.typography.titleSmall)
            Text(
                "The token is stored encrypted on this phone only, but anyone with your phone and the app " +
                    "could send messages from your test number.",
                style = MaterialTheme.typography.bodySmall,
            )
        }
    }
}

@Composable
private fun CloudTextField(field: CloudField, text: String, hasSavedToken: Boolean, onEdit: (CloudField, String) -> Unit) {
    if (field == CloudField.TOKEN) {
        TokenField(text, hasSavedToken, onEdit)
        return
    }
    // Empty required fields just keep Save disabled; mistakes show once something is typed.
    val error = CloudForm.error(field, text, hasSavedToken).takeIf { text.isNotEmpty() }
    OutlinedTextField(
        value = text,
        onValueChange = { onEdit(field, it) },
        label = { Text(field.label) },
        supportingText = { Text(error ?: field.hint) },
        isError = error != null,
        singleLine = true,
        keyboardOptions = KeyboardOptions(
            keyboardType = if (field == CloudField.PHONE_NUMBER_ID) KeyboardType.Number else KeyboardType.Phone,
            autoCorrectEnabled = false,
        ),
        modifier = Modifier
            .fillMaxWidth()
            .padding(bottom = 4.dp),
    )
}

/** The token is typed hidden, and the saved token is never shown. */
@Composable
private fun TokenField(text: String, hasSavedToken: Boolean, onEdit: (CloudField, String) -> Unit) {
    val state = rememberTextFieldState(text)
    // The view model empties the field after saving: follow it. Typing goes back to the view model.
    LaunchedEffect(text) {
        if (state.text.toString() != text) state.setTextAndPlaceCursorAtEnd(text)
    }
    LaunchedEffect(state) {
        snapshotFlow { state.text.toString() }.collect { onEdit(CloudField.TOKEN, it) }
    }
    val error = CloudForm.error(CloudField.TOKEN, text, hasSavedToken).takeIf { text.isNotEmpty() }
    OutlinedSecureTextField(
        state = state,
        label = { Text(CloudField.TOKEN.label) },
        supportingText = { Text(error ?: if (hasSavedToken) "A token is saved. Leave empty to keep it." else CloudField.TOKEN.hint) },
        isError = error != null,
        modifier = Modifier
            .fillMaxWidth()
            .padding(bottom = 4.dp),
    )
}

@Composable
private fun TestResult(test: CloudTestState, onActivate: () -> Unit, onArrived: () -> Unit) {
    val spaced = Modifier.padding(top = 12.dp)
    when (test) {
        CloudTestState.Idle -> Unit
        CloudTestState.Running -> Row(spaced, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            CircularProgressIndicator(Modifier.size(24.dp))
            Text("Checking with Meta, then sending a test message…")
        }
        is CloudTestState.Blocked -> Column(spaced, verticalArrangement = Arrangement.spacedBy(8.dp)) {
            ErrorCard(UiError("Meta is blocking sending.\n\n${test.problems}", test.details))
            Text(
                "No test message was sent and Cloud delivery stays off. Fix these in Meta Business settings " +
                    "(see docs/cloud-setup.md), then test again. Normal sharing still works.",
                style = MaterialTheme.typography.bodyMedium,
            )
        }
        is CloudTestState.Accepted -> Card(spaced.fillMaxWidth()) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    "Request accepted by Meta. Check WhatsApp. Nothing within 1 minute? Tap Activate and test again.",
                    style = MaterialTheme.typography.bodyLarge,
                )
                test.limits?.let {
                    Text("Meta limits this number:\n$it", style = MaterialTheme.typography.bodySmall)
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(onClick = onArrived) { Text("Yes, it arrived") }
                    OutlinedButton(onClick = onActivate) { Text("Activate") }
                }
            }
        }
        CloudTestState.Confirmed -> Text(
            "Cloud delivery is on. Send via Cloud now shows on the Result screen.",
            color = MaterialTheme.colorScheme.primary,
            modifier = spaced,
        )
        is CloudTestState.Failed -> ErrorCard(
            UiError(test.problem.message, test.details),
            modifier = spaced,
            extraAction = if (test.problem.action == CloudAction.OPEN_CHAT) {
                { OutlinedButton(onClick = onActivate) { Text("Open chat") } }
            } else {
                null
            },
        )
    }
}
