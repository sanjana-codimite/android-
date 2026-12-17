package com.crispstatus.app.media

import android.net.Uri
import android.os.Build
import androidx.annotation.OptIn
import androidx.media3.common.Effect
import androidx.media3.common.MediaItem
import androidx.media3.common.util.UnstableApi
import androidx.media3.effect.FrameDropEffect
import androidx.media3.effect.Presentation
import androidx.media3.transformer.Composition
import androidx.media3.transformer.EditedMediaItem
import androidx.media3.transformer.EditedMediaItemSequence
import androidx.media3.transformer.Effects
import com.crispstatus.app.data.OutputItem
import com.crispstatus.app.data.OutputStore
import com.crispstatus.app.diag.AppLog
import com.crispstatus.app.domain.BitratePlanner
import com.crispstatus.app.domain.FrameMode
import com.crispstatus.app.domain.FramePlanner
import com.crispstatus.app.domain.FrameSize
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
        val composition = composition(request, part, frame, dropFrames)
        val budget = request.limits.sizeBudgetBytes

        var videoBps = plan.videoBps
        var retries = 0
        while (true) {
            AppLog.i("Part ${index + 1}: $frame, ${videoBps / 1000} kbps video, frame drop $dropFrames")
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

    private fun composition(request: VideoRequest, part: Part, frame: FrameSize, dropFrames: Boolean): Composition {
        val mediaItem = MediaItem.Builder()
            .setUri(request.uri)
            .setClippingConfiguration(
                MediaItem.ClippingConfiguration.Builder()
                    .setStartPositionMs(part.startMs)
                    .setEndPositionMs(part.endMs)
                    .build(),
            )
            .build()
        // Keep shape: the frame already has the source's shape (give or take a pixel of even
        // rounding), so stretching never adds bars. Fit 9:16: letterbox with black bars.
        val layout = when (request.frameMode) {
            FrameMode.KEEP_SHAPE -> Presentation.LAYOUT_STRETCH_TO_FIT
            FrameMode.FIT_9_16 -> Presentation.LAYOUT_SCALE_TO_FIT
        }
        val videoEffects = buildList<Effect> {
            if (dropFrames) add(FrameDropEffect.createDefaultFrameDropEffect(request.preset.maxFps.toFloat()))
            add(Presentation.createForWidthAndHeight(frame.width, frame.height, layout))
        }
        val edited = EditedMediaItem.Builder(mediaItem)
            .setEffects(Effects(emptyList(), videoEffects))
            .build()
        val sequence = if (request.info.hasAudio) {
            EditedMediaItemSequence.withAudioAndVideoFrom(listOf(edited))
        } else {
            EditedMediaItemSequence.withVideoFrom(listOf(edited))
        }
        return Composition.Builder(sequence).apply {
            // HDR phone videos look washed out on Status unless tone-mapped to SDR. Media3 only
            // tone-maps HDR input, so this is harmless for SDR. The OpenGL tone-mapper needs API 29.
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                setHdrMode(Composition.HDR_MODE_TONE_MAP_HDR_TO_SDR_USING_OPEN_GL)
            }
        }.build()
    }

    private companion object {
        const val MIME_MP4 = "video/mp4"
        const val MAX_SIZE_RETRIES = 2
        const val RETRY_BITRATE_FACTOR = 0.85
    }
}
