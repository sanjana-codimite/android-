package com.crispstatus.app.ui.lab

import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.crispstatus.app.AppContainer
import com.crispstatus.app.data.OutputItem
import com.crispstatus.app.diag.AppLog
import com.crispstatus.app.diag.CrashReporter
import com.crispstatus.app.domain.FrameMode
import com.crispstatus.app.domain.LabReport
import com.crispstatus.app.domain.LabRow
import com.crispstatus.app.domain.LabSettings
import com.crispstatus.app.domain.LadderPlan
import com.crispstatus.app.domain.LadderPlanner
import com.crispstatus.app.domain.PresetId
import com.crispstatus.app.domain.StatusSpec
import com.crispstatus.app.job.JobRequest
import com.crispstatus.app.media.LadderRequest
import com.crispstatus.app.media.MediaInfo
import com.crispstatus.app.media.MediaKind
import com.crispstatus.app.media.UnsupportedMediaException
import com.crispstatus.app.ui.common.UiError
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.io.File

data class LabUiState(
    val uri: Uri? = null,
    val info: MediaInfo? = null,
    val loading: Boolean = false,
    val error: UiError? = null,
)

class LabViewModel(private val container: AppContainer) : ViewModel() {
    private val _ui = MutableStateFlow(LabUiState())
    val ui: StateFlow<LabUiState> = _ui.asStateFlow()
    val settings: StateFlow<LabSettings> = container.settings.labSettings
    val rows: StateFlow<List<LabRow>> = container.lab.rows

    val plan: StateFlow<LadderPlan?> = combine(_ui, settings, container.limits) { ui, settings, limits ->
        val info = ui.info ?: return@combine null
        LadderPlanner.plan(info.displayWidth, info.displayHeight, info.durationMs ?: 0, settings, limits.maxStatusSeconds)
    }.stateIn(viewModelScope, SharingStarted.Eagerly, null)

    fun load(uri: Uri) {
        _ui.value = LabUiState(uri = uri, loading = true)
        viewModelScope.launch {
            _ui.value = try {
                val info = container.probe.probe(uri)
                if (info.kind != MediaKind.VIDEO || info.durationMs == null) {
                    throw UnsupportedMediaException("Pick a video for the lab.")
                }
                AppLog.i("Lab clip ${info.displayName}: ${info.displayWidth}x${info.displayHeight}, ${info.durationMs} ms")
                LabUiState(uri = uri, info = info)
            } catch (e: UnsupportedMediaException) {
                AppLog.w("Lab could not load a clip", e)
                LabUiState(error = UiError(e.message.orEmpty(), CrashReporter.errorReport(container.app, "Lab clip", e)))
            }
        }
    }

    /** Starts the ladder export. Returns false when there's nothing to export. */
    fun export(): Boolean {
        val state = _ui.value
        val uri = state.uri ?: return false
        val info = state.info ?: return false
        val plan = plan.value?.takeIf { it.variants.isNotEmpty() } ?: return false
        AppLog.i("Lab export: ${plan.variants.joinToString { it.name }}")
        container.jobs.start(JobRequest.Ladder(LadderRequest(uri, info, plan)))
        return true
    }

    /** The exported file, while it still exists (outputs are deleted after 24 h). */
    fun fileOf(row: LabRow): File? = File(container.store.outDir, row.fileName).takeIf { it.exists() }

    fun outputOf(row: LabRow, file: File) = OutputItem(
        file = file,
        mimeType = "video/mp4",
        label = row.name,
        sizeBytes = row.sent.sizeBytes,
        durationMs = row.sent.durationMs,
        videoBitrateBps = row.sent.videoBitrateBps,
        width = row.sent.width,
        height = row.sent.height,
        overBudget = false,
    )

    /**
     * "Use these settings": the Custom preset becomes this row's settings and new videos start
     * with it (CLAUDE.md Phase 8).
     */
    fun useSettings(row: LabRow, onDone: (String) -> Unit) {
        viewModelScope.launch {
            val repo = container.settings
            val overrides = repo.overrides.first()
            repo.save(
                overrides.copy(
                    customShortSidePx = StatusSpec.LAB_SHORT_SIDE_PX,
                    customMaxFps = row.fps,
                    presetMaxVideoBps = overrides.presetMaxVideoBps + (PresetId.CUSTOM to row.videoKbps * 1000),
                ),
            )
            repo.saveVideoDefaults(
                repo.videoDefaults.value.copy(
                    presetId = PresetId.CUSTOM,
                    frameMode = if (row.exactFrame) FrameMode.EXACT_16_9 else FrameMode.KEEP_SHAPE,
                    denoise = row.denoise,
                ),
            )
            AppLog.i("Lab settings of ${row.name} are now the defaults")
            onDone("New videos now start with Custom: ${StatusSpec.LAB_SHORT_SIDE_PX}p, ${row.fps} fps, ${row.videoKbps} kbps.")
        }
    }

    fun report(): String = LabReport.text(rows.value, CrashReporter.deviceSummary(container.app))

    fun clearResults() {
        viewModelScope.launch { container.lab.clear() }
    }
}
