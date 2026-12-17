package com.crispstatus.app.ui.inspector

import android.content.Context
import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.crispstatus.app.diag.AppLog
import com.crispstatus.app.diag.CrashReporter
import com.crispstatus.app.media.MediaInfo
import com.crispstatus.app.media.MediaProbe
import com.crispstatus.app.media.UnsupportedMediaException
import com.crispstatus.app.ui.common.UiError
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

sealed interface InspectorState {
    data object Idle : InspectorState
    data object Loading : InspectorState
    data class Loaded(val info: MediaInfo) : InspectorState
    data class Failed(val error: UiError) : InspectorState
}

class InspectorViewModel(private val probe: MediaProbe, private val appContext: Context) : ViewModel() {
    private val _state = MutableStateFlow<InspectorState>(InspectorState.Idle)
    val state: StateFlow<InspectorState> = _state.asStateFlow()

    fun inspect(uri: Uri) {
        _state.value = InspectorState.Loading
        viewModelScope.launch {
            _state.value = try {
                val info = probe.probe(uri)
                AppLog.i("Inspected ${info.displayName}")
                InspectorState.Loaded(info)
            } catch (e: UnsupportedMediaException) {
                AppLog.w("Inspector could not read a file", e)
                InspectorState.Failed(
                    UiError(e.message ?: "Can't read this file.", CrashReporter.errorReport(appContext, "Inspector", e)),
                )
            }
        }
    }
}
