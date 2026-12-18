package com.crispstatus.app.media

import android.net.Uri
import androidx.annotation.OptIn
import androidx.media3.common.util.UnstableApi
import com.crispstatus.app.data.OutputItem
import com.crispstatus.app.data.OutputStore
import com.crispstatus.app.diag.AppLog
import com.crispstatus.app.domain.BitratePlanner
import com.crispstatus.app.domain.FrameMode
import com.crispstatus.app.domain.FramePlanner
import com.crispstatus.app.domain.Limits
import com.crispstatus.app.domain.Part
import com.crispstatus.app.domain.Preset
import java.io.File

/** Everything needed to optimize one video into one or more status parts. */
data class VideoRequest(
    val uri: Uri,
    val info: MediaInfo,
    val parts: List<Part>,
    val preset: Preset,
    val frameMode: FrameMode,
    val limits: Limits,
    val denoise: Boolean = false,
) {
    val estimatedBytes: Long
        get() = parts.sumOf { BitratePlanner.plan(it.durationMs, info.hasAudio, preset.maxVideoBps, limits).estimatedBytes }
}

/** Re-encodes video parts with Media3 Transformer (CLAUDE.md 5.5). */
@OptIn(UnstableApi::class)
class VideoOptimizer(
    private val runner: TransformerRunner,
    private val probe: MediaProbe,
    private val store: OutputStore,
) {
    /**
     * Encodes every part in order and returns the files. [onProgress] gets the part index and that
     * part's progress (0..1). On failure or cancellation all files of this request are deleted.
     */
    suspend fun optimize(request: VideoRequest, onProgress: (partIndex: Int, fraction: Float) -> Unit): List<OutputItem> {
        val stamp = store.newJobStamp()
        val created = mutableListOf<File>()
        try {
            return request.parts.mapIndexed { index, part ->
                val file = store.outputFile(stamp, "part${index + 1}.mp4")
                created += file
                encodePart(request, index, part, file) { onProgress(index, it) }
            }
        } catch (e: Throwable) {
            created.forEach { it.delete() }
            throw e
        }
    }

    private suspend fun encodePart(
        request: VideoRequest,
        index: Int,
        part: Part,
        file: File,
        onProgress: (Float) -> Unit,
    ): OutputItem {
        val info = request.info
        val frame = FramePlanner.plan(info.displayWidth, info.displayHeight, request.preset.shortSidePx, request.frameMode)
        val plan = BitratePlanner.plan(part.durationMs, info.hasAudio, request.preset.maxVideoBps, request.limits)
        val dropFrames = FramePlanner.needsFrameDrop(info.fps, request.preset.maxFps)
        val composition = Compositions.clip(
            request.uri, info, part.startMs, part.endMs, frame, request.frameMode, request.preset.maxFps, request.denoise,
        )
        val budget = request.limits.sizeBudgetBytes

        var videoBps = plan.videoBps
        var retries = 0
        while (true) {
            AppLog.i("Part ${index + 1}: $frame, ${videoBps / 1000} kbps video, frame drop $dropFrames, denoise ${request.denoise}")
            runner.export(composition, file, videoBps, plan.audioBps.takeIf { it > 0 }, onProgress)
            val size = file.length()
            if (size <= budget || retries == MAX_SIZE_RETRIES) break
            retries++
            videoBps = (videoBps * RETRY_BITRATE_FACTOR).toInt()
            AppLog.w("Part ${index + 1} is $size bytes, over the $budget byte budget. Retry $retries.")
        }

        val result = probe.probe(Uri.fromFile(file))
        val size = file.length()
        AppLog.i("Part ${index + 1} done: $size bytes, ${result.videoBitrateBps} bps")
        return OutputItem(
            file = file,
            mimeType = MIME_MP4,
            label = "Part ${index + 1}",
            sizeBytes = size,
            durationMs = result.durationMs ?: part.durationMs,
            videoBitrateBps = result.videoBitrateBps,
            width = result.displayWidth,
            height = result.displayHeight,
            overBudget = size > budget,
        )
    }

    private companion object {
        const val MIME_MP4 = "video/mp4"
        const val MAX_SIZE_RETRIES = 2
        const val RETRY_BITRATE_FACTOR = 0.85
    }
}
