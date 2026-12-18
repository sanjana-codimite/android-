package com.crispstatus.app.ui.photo

import android.net.Uri
import androidx.lifecycle.ViewModel
import com.crispstatus.app.AppContainer
import com.crispstatus.app.diag.AppLog
import com.crispstatus.app.domain.StatusSpec
import com.crispstatus.app.job.JobRequest
import com.crispstatus.app.media.PhotoMode
import com.crispstatus.app.media.PhotoRequest
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

data class PhotoUiState(
    val uris: List<Uri> = emptyList(),
    val mode: PhotoMode = PhotoMode.IMAGE,
    val videoSeconds: Int = StatusSpec.PHOTO_AS_VIDEO_DEFAULT_SECONDS,
    val fill: Boolean = false,
)

class PhotoViewModel(private val container: AppContainer) : ViewModel() {
    // Cloud delivery: Photo as video looks sharpest and isn't held to the 5 MB image limit (CLAUDE.md 13.3).
    private val _ui = MutableStateFlow(
        PhotoUiState(mode = if (container.cloud.ready.value) PhotoMode.VIDEO else PhotoMode.IMAGE),
    )
    val ui: StateFlow<PhotoUiState> = _ui.asStateFlow()

    fun setPhotos(uris: List<Uri>) {
        if (uris.isNotEmpty()) _ui.update { it.copy(uris = uris) }
    }

    fun setMode(mode: PhotoMode) = _ui.update { it.copy(mode = mode) }

    fun setVideoSeconds(seconds: Int) = _ui.update {
        it.copy(videoSeconds = seconds.coerceIn(StatusSpec.PHOTO_AS_VIDEO_MIN_SECONDS, StatusSpec.PHOTO_AS_VIDEO_MAX_SECONDS))
    }

    fun setFill(fill: Boolean) = _ui.update { it.copy(fill = fill) }

    /** Starts the job. Returns false when no photos are picked. */
    fun optimize(): Boolean {
        val state = _ui.value
        if (state.uris.isEmpty()) return false
        AppLog.i("Optimize ${state.uris.size} photo(s) as ${state.mode}")
        container.jobs.start(JobRequest.Photos(PhotoRequest(state.uris, state.mode, state.videoSeconds, state.fill)))
        return true
    }
}
