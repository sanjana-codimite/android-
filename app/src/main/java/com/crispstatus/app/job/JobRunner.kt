package com.crispstatus.app.job

import android.content.Context
import androidx.annotation.OptIn
import androidx.media3.common.util.UnstableApi
import androidx.media3.transformer.ExportException
import com.crispstatus.app.data.LabStore
import com.crispstatus.app.data.OutputItem
import com.crispstatus.app.data.OutputStore
import com.crispstatus.app.diag.AppLog
import com.crispstatus.app.diag.CrashReporter
import com.crispstatus.app.domain.PresetId
import com.crispstatus.app.media.LadderExporter
import com.crispstatus.app.media.LadderRequest
import com.crispstatus.app.media.PhotoMode
import com.crispstatus.app.media.PhotoOptimizer
import com.crispstatus.app.media.PhotoRequest
import com.crispstatus.app.media.PhotoToVideo
import com.crispstatus.app.media.UnsupportedMediaException
import com.crispstatus.app.media.VideoOptimizer
import com.crispstatus.app.media.VideoRequest
import com.crispstatus.app.ui.common.UiError
import com.crispstatus.app.ui.common.formatMegabytes
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import java.io.File

sealed interface JobRequest {
    val itemCount: Int
    val estimatedBytes: Long

    data class Video(val request: VideoRequest) : JobRequest {
        override val itemCount get() = request.parts.size
        override val estimatedBytes get() = request.estimatedBytes
    }

    data class Photos(val request: PhotoRequest) : JobRequest {
        override val itemCount get() = request.uris.size
        override val estimatedBytes get() = request.estimatedBytes
    }

    /** The Quality lab ladder (CLAUDE.md Phase 8). */
    data class Ladder(val request: LadderRequest) : JobRequest {
        override val itemCount get() = request.plan.variants.size
        override val estimatedBytes get() = request.estimatedBytes
    }
}

sealed interface JobState {
    data object Idle : JobState

    data class Running(val title: String, val itemIndex: Int, val itemCount: Int, val overall: Float) : JobState

    data class Done(val outputs: List<OutputItem>) : JobState

    data class Failed(val error: UiError, val canTryFastLoading: Boolean) : JobState

    data object Cancelled : JobState
}

private class NotEnoughSpaceException(message: String) : Exception(message)

/**
 * Runs one optimize job at a time in an app-wide scope, so it keeps going while the user moves
 * between screens. All state changes happen on the main thread.
 */
@OptIn(UnstableApi::class)
class JobRunner(
    private val appContext: Context,
    private val scope: CoroutineScope,
    private val store: OutputStore,
    private val videoOptimizer: VideoOptimizer,
    private val photoOptimizer: PhotoOptimizer,
    private val photoToVideo: PhotoToVideo,
    private val ladderExporter: LadderExporter,
    private val labStore: LabStore,
) {
    private val _state = MutableStateFlow<JobState>(JobState.Idle)
    val state: StateFlow<JobState> = _state.asStateFlow()

    private var job: Job? = null
    private var lastRequest: JobRequest? = null

    fun start(request: JobRequest) {
        job?.cancel()
        lastRequest = request
        _state.value = JobState.Running(titleOf(request), 0, request.itemCount, 0f)
        job = scope.launch { run(request) }
    }

    fun cancel() {
        job?.cancel()
        job = null
        AppLog.i("Job cancelled")
        _state.value = JobState.Cancelled
    }

    /** "Try Fast loading preset" after an encoder failure. */
    fun retryWithFastLoading() {
        val last = lastRequest as? JobRequest.Video ?: return
        val video = last.request
        start(JobRequest.Video(video.copy(preset = video.limits.preset(PresetId.FAST_LOADING))))
    }

    /** Back to idle once the UI has dealt with a cancelled or failed job. */
    fun clear() {
        if (_state.value !is JobState.Running) _state.value = JobState.Idle
    }

    private suspend fun run(request: JobRequest) {
        val title = titleOf(request)
        val progress = { index: Int, fraction: Float -> report(title, index, request.itemCount, fraction) }
        try {
            checkFreeSpace(request)
            val outputs = when (request) {
                is JobRequest.Video -> videoOptimizer.optimize(request.request, progress)
                is JobRequest.Photos -> optimizePhotos(request.request, progress)
                is JobRequest.Ladder -> ladderExporter.export(request.request, progress).let { result ->
                    labStore.add(result.rows)
                    result.outputs
                }
            }
            AppLog.i("Job done: ${outputs.size} file(s)")
            _state.value = JobState.Done(outputs)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            AppLog.e("Job failed", e)
            _state.value = JobState.Failed(
                UiError(messageFor(e), CrashReporter.errorReport(appContext, "Optimize failed", e)),
                canTryFastLoading = request is JobRequest.Video &&
                    e is ExportException &&
                    request.request.preset.id != PresetId.FAST_LOADING,
            )
        }
    }

    /** Each photo becomes its own file. On failure or cancellation all files of the job are deleted. */
    private suspend fun optimizePhotos(request: PhotoRequest, onProgress: (Int, Float) -> Unit): List<OutputItem> {
        val stamp = store.newJobStamp()
        val created = mutableListOf<File>()
        try {
            return request.uris.mapIndexed { index, uri ->
                onProgress(index, 0f)
                val label = "Photo ${index + 1}"
                when (request.mode) {
                    PhotoMode.IMAGE -> {
                        val file = store.outputFile(stamp, "photo${index + 1}.jpg").also { created += it }
                        photoOptimizer.toJpeg(uri, file, label)
                    }
                    PhotoMode.VIDEO -> {
                        val file = store.outputFile(stamp, "photo${index + 1}.mp4").also { created += it }
                        photoToVideo.toVideo(uri, file, request.videoSeconds, request.fill, label) {
                            onProgress(index, it)
                        }
                    }
                }
            }
        } catch (e: Throwable) {
            created.forEach { it.delete() }
            throw e
        }
    }

    private fun report(title: String, index: Int, count: Int, fraction: Float) {
        if (_state.value !is JobState.Running) return
        val overall = ((index + fraction.coerceIn(0f, 1f)) / count).coerceIn(0f, 1f)
        _state.value = JobState.Running(title, index, count, overall)
    }

    private fun checkFreeSpace(request: JobRequest) {
        val needed = (request.estimatedBytes * SPACE_MARGIN).toLong() + SPACE_RESERVE_BYTES
        val free = store.freeBytes()
        if (free < needed) {
            throw NotEnoughSpaceException(
                "Not enough free space. This needs about ${formatMegabytes(needed)}, " +
                    "but only ${formatMegabytes(free)} is free. Delete some files and try again.",
            )
        }
    }

    private fun messageFor(e: Exception): String = when (e) {
        is NotEnoughSpaceException, is UnsupportedMediaException -> e.message.orEmpty()
        is ExportException ->
            "The phone's video encoder failed (${e.errorCodeName}). ${e.message.orEmpty()}".trim()
        else -> "Something went wrong: ${e.javaClass.simpleName}. ${e.message.orEmpty()}".trim()
    }

    private fun titleOf(request: JobRequest) = when (request) {
        is JobRequest.Video -> "Optimizing video"
        is JobRequest.Photos -> if (request.itemCount > 1) "Preparing photos" else "Preparing photo"
        is JobRequest.Ladder -> "Exporting the lab ladder"
    }

    private companion object {
        const val SPACE_MARGIN = 1.2
        const val SPACE_RESERVE_BYTES = 50L * 1024 * 1024
    }
}
