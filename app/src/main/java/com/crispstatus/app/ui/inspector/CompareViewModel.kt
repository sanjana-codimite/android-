package com.crispstatus.app.ui.inspector

import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.crispstatus.app.AppContainer
import com.crispstatus.app.diag.AppLog
import com.crispstatus.app.diag.CrashReporter
import com.crispstatus.app.domain.CopyCompare
import com.crispstatus.app.domain.FileStats
import com.crispstatus.app.domain.LabReport
import com.crispstatus.app.media.MediaKind
import com.crispstatus.app.media.UnsupportedMediaException
import com.crispstatus.app.ui.common.UiError
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class CompareState(
    val sent: FileStats? = null,
    val copy: FileStats? = null,
    /** The lab row the sent file comes from; WhatsApp's copy is saved to it. */
    val labRowId: String? = null,
    val labRowName: String? = null,
    val busy: Boolean = false,
    val error: UiError? = null,
)

/** Compares a sent file with WhatsApp's copy of it (CLAUDE.md Phase 8). */
class CompareViewModel(private val container: AppContainer, labRowId: String?) : ViewModel() {
    private val _state = MutableStateFlow(
        container.lab.rows.value.find { it.id == labRowId }
            ?.let { CompareState(sent = it.sent, copy = it.copy, labRowId = it.id, labRowName = it.name) }
            ?: CompareState(),
    )
    val state: StateFlow<CompareState> = _state.asStateFlow()

    /** Another sent file: no longer tied to a lab row. */
    fun pickSent(uri: Uri) = load(uri) { state, stats -> state.copy(sent = stats, labRowId = null, labRowName = null) }

    fun pickCopy(uri: Uri) = load(uri) { state, stats -> state.copy(copy = stats) }

    /** The comparison as text, for "Copy comparison". */
    fun report(): String? {
        val state = _state.value
        val sent = state.sent ?: return null
        val copy = state.copy ?: return null
        return buildString {
            appendLine("Sent:     ${sent.name}: ${LabReport.stats(sent)}")
            appendLine("WhatsApp: ${copy.name}: ${LabReport.stats(copy)}")
            append("Result:   ${CopyCompare.compare(sent, copy).describe()}")
        }
    }

    private fun load(uri: Uri, apply: (CompareState, FileStats) -> CompareState) {
        _state.update { it.copy(busy = true, error = null) }
        viewModelScope.launch {
            try {
                val info = container.probe.probe(uri)
                if (info.kind != MediaKind.VIDEO) throw UnsupportedMediaException("Pick a video to compare.")
                val stats = container.probe.fileStats(uri, info)
                val updated = apply(_state.value, stats).copy(busy = false)
                _state.value = updated
                val rowId = updated.labRowId
                if (rowId != null && updated.copy == stats) {
                    container.lab.setCopy(rowId, stats)
                    AppLog.i("Lab ${updated.labRowName}: WhatsApp's copy saved")
                }
            } catch (e: UnsupportedMediaException) {
                AppLog.w("Compare could not read a file", e)
                _state.update {
                    it.copy(busy = false, error = UiError(e.message.orEmpty(), CrashReporter.errorReport(container.app, "Compare", e)))
                }
            }
        }
    }
}
