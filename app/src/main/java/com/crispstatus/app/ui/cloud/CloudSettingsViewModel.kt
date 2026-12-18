package com.crispstatus.app.ui.cloud

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.crispstatus.app.AppContainer
import com.crispstatus.app.cloud.CloudErrors
import com.crispstatus.app.cloud.CloudProblem
import com.crispstatus.app.cloud.CloudSettings
import com.crispstatus.app.cloud.CloudTestOutcome
import com.crispstatus.app.diag.AppLog
import com.crispstatus.app.diag.CrashReporter
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

sealed interface CloudTestState {
    data object Idle : CloudTestState
    data object Running : CloudTestState

    /** Meta's health check blocks sending; [problems] is Meta's own text. Nothing was sent. */
    data class Blocked(val problems: String, val details: String) : CloudTestState

    /** Meta accepted the test message; waiting for the owner to confirm it arrived. */
    data class Accepted(val limits: String?) : CloudTestState

    /** The owner confirmed: Cloud delivery is on. */
    data object Confirmed : CloudTestState

    data class Failed(val problem: CloudProblem, val details: String) : CloudTestState
}

class CloudSettingsViewModel(private val container: AppContainer) : ViewModel() {
    private val repo = container.cloud
    val settings: StateFlow<CloudSettings> = repo.settings

    /** Field texts; null until the stored settings are loaded. */
    private val _texts = MutableStateFlow<Map<CloudField, String>?>(null)
    val texts: StateFlow<Map<CloudField, String>?> = _texts.asStateFlow()

    private val _test = MutableStateFlow<CloudTestState>(CloudTestState.Idle)
    val test: StateFlow<CloudTestState> = _test.asStateFlow()

    init {
        viewModelScope.launch { _texts.value = CloudForm.texts(repo.current()) }
    }

    fun edit(field: CloudField, text: String) = _texts.update { it?.plus(field to text) }

    fun canSave(): Boolean = values() != null

    fun save(onSaved: (CloudFormValues) -> Unit) {
        val values = values() ?: return
        viewModelScope.launch {
            persist(values)
            onSaved(values)
        }
    }

    /** Saves, asks Meta's health check, then sends "Crisp Status connected" unless sending is blocked. */
    fun testConnection() {
        val values = values() ?: return
        _test.value = CloudTestState.Running
        viewModelScope.launch {
            _test.value = try {
                persist(values)
                when (val outcome = container.cloudSender.testConnection()) {
                    is CloudTestOutcome.Blocked -> CloudTestState.Blocked(
                        problems = outcome.health.problems(),
                        details = CrashReporter.errorReport(container.app, "Cloud health check\n${outcome.health.summary()}", null),
                    )
                    is CloudTestOutcome.Accepted -> CloudTestState.Accepted(outcome.health.problems().ifEmpty { null })
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                AppLog.e("Cloud test connection failed", e)
                CloudTestState.Failed(CloudErrors.describe(e), CrashReporter.errorReport(container.app, "Test connection", e))
            }
        }
    }

    /** "Yes, it arrived": only now does Cloud delivery turn on (CLAUDE.md 13.4.1). */
    fun confirmArrived() {
        viewModelScope.launch {
            container.cloudSender.confirmArrived()
            _test.value = CloudTestState.Confirmed
        }
    }

    fun remove(onRemoved: () -> Unit) {
        viewModelScope.launch {
            repo.clear()
            _texts.value = CloudForm.texts(CloudSettings())
            _test.value = CloudTestState.Idle
            onRemoved()
        }
    }

    private fun values(): CloudFormValues? = _texts.value?.let { CloudForm.parse(it, settings.value.hasToken) }

    private suspend fun persist(values: CloudFormValues) {
        repo.save(values.phoneNumberId, values.businessNumber, values.ownerNumber, values.token)
        // The token is stored now; clear it from the screen.
        _texts.update { it?.plus(CloudField.TOKEN to "") }
    }
}
