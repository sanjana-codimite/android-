package com.crispstatus.app.media

import android.net.Uri
import androidx.annotation.OptIn
import androidx.media3.common.util.UnstableApi
import com.crispstatus.app.data.OutputItem
import com.crispstatus.app.data.OutputStore
import com.crispstatus.app.diag.AppLog
import com.crispstatus.app.domain.FrameMode
import com.crispstatus.app.domain.LabRow
import com.crispstatus.app.domain.LadderPlan
import com.crispstatus.app.domain.StatusSpec
import java.io.File

/** One clip and its planned ladder (CLAUDE.md Phase 8). */
data class LadderRequest(val uri: Uri, val info: MediaInfo, val plan: LadderPlan) {
    val estimatedBytes: Long
        get() = plan.variants.sumOf { variant ->
            val audioBps = if (info.hasAudio) StatusSpec.LAB_AUDIO_BPS else 0
            (variant.videoBps + audioBps).toLong() * variant.durationMs / 8000
        }
}

data class LadderResult(val outputs: List<OutputItem>, val rows: List<LabRow>)

/**
 * Exports every variant of the ladder from the start of the clip: H.264 Main without B-frames
 * (see [StatusEncoderFactory]), AAC-LC 44.1 kHz stereo 128 kbps, fast start. Unlike normal
 * optimizing, the bitrate is fixed: no size budget and no retries, because that is the experiment.
 */
@OptIn(UnstableApi::class)
class LadderExporter(
    private val runner: TransformerRunner,
    private val probe: MediaProbe,
    private val store: OutputStore,
) {
    /** On failure or cancellation all files of this ladder are deleted. */
    suspend fun export(request: LadderRequest, onProgress: (index: Int, fraction: Float) -> Unit): LadderResult {
        val stamp = store.newJobStamp()
        val created = mutableListOf<File>()
        val info = request.info
        val audioBps = if (info.hasAudio) StatusSpec.LAB_AUDIO_BPS else null
        try {
            val results = request.plan.variants.mapIndexed { index, variant ->
                val file = store.outputFile(stamp, "${variant.name}.mp4").also { created += it }
                val composition = Compositions.clip(
                    uri = request.uri,
                    info = info,
                    startMs = 0,
                    endMs = variant.durationMs,
                    frame = variant.frame,
                    frameMode = if (variant.exactFrame) FrameMode.EXACT_16_9 else FrameMode.KEEP_SHAPE,
                    maxFps = variant.fps,
                    denoise = variant.denoise,
                    audioProcessors = Compositions.labAudio(info.audioChannels),
                )
                AppLog.i("Lab ${variant.name}: ${variant.frame}, ${variant.fps} fps, ${variant.durationMs} ms")
                runner.export(composition, file, variant.videoBps, audioBps) { onProgress(index, it) }
                val stats = probe.fileStats(Uri.fromFile(file))
                AppLog.i("Lab ${variant.name} done: ${stats.sizeBytes} bytes, ${stats.videoBitrateBps} bps")
                val output = OutputItem(
                    file = file,
                    mimeType = "video/mp4",
                    label = variant.name,
                    sizeBytes = stats.sizeBytes,
                    durationMs = stats.durationMs,
                    videoBitrateBps = stats.videoBitrateBps,
                    width = stats.width,
                    height = stats.height,
                    overBudget = false,
                )
                val row = LabRow(
                    id = "${stamp}_${variant.name}",
                    name = variant.name,
                    createdAtMillis = System.currentTimeMillis(),
                    videoKbps = variant.videoBps / 1000,
                    fps = variant.fps,
                    denoise = variant.denoise,
                    exactFrame = variant.exactFrame,
                    fileName = file.name,
                    sent = stats,
                )
                output to row
            }
            return LadderResult(results.map { it.first }, results.map { it.second })
        } catch (e: Throwable) {
            created.forEach { it.delete() }
            throw e
        }
    }
}
