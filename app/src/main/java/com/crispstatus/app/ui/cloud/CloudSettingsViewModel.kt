package com.crispstatus.app.ui.cloud

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.crispstatus.app.AppContainer
import com.crispstatus.app.cloud.CloudErrors
import com.crispstatus.app.cloud.CloudProblem
import com.crispstatus.app.cloud.CloudSettings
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
    data object Passed : CloudTestState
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

    /** Saves, then sends "Crisp Status connected" to the owner's number. */
    fun testConnection() {
        val values = values() ?: return
        _test.value = CloudTestState.Running
        viewModelScope.launch {
            _test.value = try {
                persist(values)
                container.cloudSender.testConnection()
                CloudTestState.Passed
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                AppLog.e("Cloud test connection failed", e)
                CloudTestState.Failed(CloudErrors.describe(e), CrashReporter.errorReport(container.app, "Test connection", e))
            }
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
