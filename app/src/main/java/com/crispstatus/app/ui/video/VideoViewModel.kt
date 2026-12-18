package com.crispstatus.app.ui.video

import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.crispstatus.app.AppContainer
import com.crispstatus.app.diag.AppLog
import com.crispstatus.app.diag.CrashReporter
import com.crispstatus.app.domain.BitratePlan
import com.crispstatus.app.domain.BitratePlanner
import com.crispstatus.app.domain.FrameMode
import com.crispstatus.app.domain.FramePlanner
import com.crispstatus.app.domain.FrameSize
import com.crispstatus.app.domain.Limits
import com.crispstatus.app.domain.Preset
import com.crispstatus.app.domain.PresetId
import com.crispstatus.app.domain.SplitPlan
import com.crispstatus.app.domain.SplitPlanner
import com.crispstatus.app.domain.StatusSpec
import com.crispstatus.app.job.JobRequest
import com.crispstatus.app.media.MediaInfo
import com.crispstatus.app.media.MediaKind
import com.crispstatus.app.media.UnsupportedMediaException
import com.crispstatus.app.media.VideoRequest
import com.crispstatus.app.ui.common.UiError
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlin.math.min

data class VideoUiState(
    val uri: Uri? = null,
    val info: MediaInfo? = null,
    val loading: Boolean = false,
    val error: UiError? = null,
    val startMs: Long = 0,
    val endMs: Long = 0,
    /** Where the preview should show: the trim handle that moved last. */
    val previewMs: Long = 0,
    val split: Boolean = false,
    val segmentSeconds: Int = StatusSpec.SPLIT_OPTIONS_SECONDS.first(),
    val frameMode: FrameMode = FrameMode.KEEP_SHAPE,
    val presetId: PresetId = PresetId.SHARP,
    val denoise: Boolean = false,
)

/** The live "N part(s) · ~X MB each · Y Mbps" estimate. [bitrate] is for the longest part. */
data class VideoEstimate(
    val plan: SplitPlan,
    val preset: Preset,
    val frame: FrameSize,
    val segmentSeconds: Int,
    val bitrate: BitratePlan?,
)

class VideoViewModel(private val container: AppContainer) : ViewModel() {
    private val _ui = MutableStateFlow(initialState())
    val ui: StateFlow<VideoUiState> = _ui.asStateFlow()
    val limits: StateFlow<Limits> = container.limits

    val estimate: StateFlow<VideoEstimate?> = combine(_ui, limits, ::estimateFor)
        .stateIn(viewModelScope, SharingStarted.Eagerly, null)

    fun load(uri: Uri) {
        _ui.update {
            VideoUiState(
                uri = uri,
                loading = true,
                split = it.split,
                segmentSeconds = it.segmentSeconds,
                frameMode = it.frameMode,
                presetId = it.presetId,
                denoise = it.denoise,
            )
        }
        viewModelScope.launch {
            try {
                val info = container.probe.probe(uri)
                if (info.kind != MediaKind.VIDEO) {
                    throw UnsupportedMediaException("That's a photo. Use Photo on the home screen for photos.")
                }
                val duration = info.durationMs
                    ?: throw UnsupportedMediaException("Can't read the length of \"${info.displayName}\".")
                AppLog.i(
                    "Video ${info.displayName}: ${info.displayWidth}x${info.displayHeight}, ${info.fps} fps, " +
                        "$duration ms, ${info.videoBitrateBps} bps, HDR ${info.isHdr}, audio ${info.hasAudio}",
                )
                _ui.update { it.copy(info = info, loading = false, startMs = 0, endMs = duration, previewMs = 0) }
            } catch (e: UnsupportedMediaException) {
                AppLog.w("Could not load video", e)
                val error = UiError(e.message.orEmpty(), CrashReporter.errorReport(container.app, "Load video", e))
                _ui.update { it.copy(loading = false, error = error) }
            }
        }
    }

    fun setRange(startMs: Long, endMs: Long) = _ui.update {
        it.copy(startMs = startMs, endMs = endMs, previewMs = if (startMs != it.startMs) startMs else endMs)
    }

    fun trimToStatusLength() = _ui.update {
        it.copy(endMs = min(it.endMs, it.startMs + limits.value.maxStatusMs), previewMs = it.startMs)
    }

    fun setSplit(split: Boolean) = _ui.update { it.copy(split = split) }

    fun setSegmentSeconds(seconds: Int) = _ui.update { it.copy(segmentSeconds = seconds) }

    fun setFrameMode(mode: FrameMode) = _ui.update { it.copy(frameMode = mode) }

    fun setPreset(id: PresetId) = _ui.update { it.copy(presetId = id) }

    fun setDenoise(denoise: Boolean) = _ui.update { it.copy(denoise = denoise) }

    /** Starts optimizing. Returns false when the current choices can't be optimized. */
    fun optimize(): Boolean {
        val state = _ui.value
        val uri = state.uri ?: return false
        val info = state.info ?: return false
        val estimate = estimate.value ?: return false
        val parts = (estimate.plan as? SplitPlan.Parts)?.parts ?: return false
        AppLog.i("Optimize: ${parts.size} part(s), ${estimate.preset.label}, ${state.frameMode}, denoise ${state.denoise}")
        container.jobs.start(
            JobRequest.Video(VideoRequest(uri, info, parts, estimate.preset, state.frameMode, limits.value, state.denoise)),
        )
        return true
    }

    /**
     * The saved defaults (Settings, or "Use these settings" in the Quality lab). Cloud delivery caps
     * parts at 16 MB, so it also starts in Split 30 s, the sharpest choice (CLAUDE.md 13.3).
     */
    private fun initialState(): VideoUiState {
        val defaults = container.settings.videoDefaults.value
        return VideoUiState(
            split = defaults.split30 || container.cloud.ready.value,
            segmentSeconds = StatusSpec.CLOUD_DEFAULT_SPLIT_SECONDS,
            frameMode = defaults.frameMode,
            presetId = defaults.presetId,
            denoise = defaults.denoise,
        )
    }

    private fun estimateFor(state: VideoUiState, limits: Limits): VideoEstimate? {
        val info = state.info ?: return null
        val options = limits.splitOptionsSeconds
        val segment = if (state.segmentSeconds in options) state.segmentSeconds else options.last()
        val plan = if (state.split) {
            SplitPlanner.split(state.startMs, state.endMs, segment, limits.maxStatusSeconds)
        } else {
            SplitPlanner.fullLength(state.startMs, state.endMs, limits.maxStatusSeconds)
        }
        val preset = limits.preset(state.presetId)
        val longest = (plan as? SplitPlan.Parts)?.parts?.maxBy { it.durationMs }
        return VideoEstimate(
            plan = plan,
            preset = preset,
            frame = FramePlanner.plan(info.displayWidth, info.displayHeight, preset.shortSidePx, state.frameMode),
            segmentSeconds = segment,
            bitrate = longest?.let { BitratePlanner.plan(it.durationMs, info.hasAudio, preset.maxVideoBps, limits) },
        )
    }
}
