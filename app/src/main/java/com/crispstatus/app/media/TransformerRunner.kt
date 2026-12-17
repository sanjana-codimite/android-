package com.crispstatus.app.media

import android.content.Context
import android.os.Handler
import android.os.Looper
import androidx.annotation.OptIn
import androidx.media3.common.MimeTypes
import androidx.media3.common.util.UnstableApi
import androidx.media3.transformer.AudioEncoderSettings
import androidx.media3.transformer.Composition
import androidx.media3.transformer.DefaultEncoderFactory
import androidx.media3.transformer.ExportException
import androidx.media3.transformer.ExportResult
import androidx.media3.transformer.ProgressHolder
import androidx.media3.transformer.Transformer
import androidx.media3.transformer.VideoEncoderSettings
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import java.io.File
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/**
 * Runs one Media3 Transformer export to H.264/AAC MP4 as a suspend function.
 * Cancelling the coroutine cancels the export. Progress (0..1) is polled every 250 ms.
 */
@OptIn(UnstableApi::class)
class TransformerRunner(private val context: Context) {

    suspend fun export(
        composition: Composition,
        output: File,
        videoBps: Int,
        audioBps: Int?,
        onProgress: (Float) -> Unit,
    ): ExportResult = withContext(Dispatchers.Main) {
        // Transformer must be built and driven on a Looper thread: the main thread here.
        output.delete()
        var transformer: Transformer? = null
        val poller = launch {
            val holder = ProgressHolder()
            while (true) {
                delay(PROGRESS_POLL_MS)
                val running = transformer ?: continue
                if (running.getProgress(holder) == Transformer.PROGRESS_STATE_AVAILABLE) {
                    onProgress(holder.progress / 100f)
                }
            }
        }
        try {
            suspendCancellableCoroutine { continuation ->
                val encoders = DefaultEncoderFactory.Builder(context)
                    .setRequestedVideoEncoderSettings(VideoEncoderSettings.Builder().setBitrate(videoBps).build())
                    .setEnableFallback(true)
                if (audioBps != null) {
                    encoders.setRequestedAudioEncoderSettings(AudioEncoderSettings.Builder().setBitrate(audioBps).build())
                }
                val created = Transformer.Builder(context)
                    .setVideoMimeType(MimeTypes.VIDEO_H264)
                    .setAudioMimeType(MimeTypes.AUDIO_AAC)
                    .setEncoderFactory(encoders.build())
                    .addListener(object : Transformer.Listener {
                        override fun onCompleted(composition: Composition, exportResult: ExportResult) {
                            continuation.resume(exportResult)
                        }

                        override fun onError(
                            composition: Composition,
                            exportResult: ExportResult,
                            exportException: ExportException,
                        ) {
                            continuation.resumeWithException(exportException)
                        }
                    })
                    .build()
                transformer = created
                continuation.invokeOnCancellation { onMainThread { created.cancel() } }
                created.start(composition, output.absolutePath)
            }
        } finally {
            poller.cancel()
        }
    }

    private fun onMainThread(block: () -> Unit) {
        if (Looper.myLooper() == Looper.getMainLooper()) block() else Handler(Looper.getMainLooper()).post(block)
    }

    private companion object {
        const val PROGRESS_POLL_MS = 250L
    }
}
