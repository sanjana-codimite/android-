package com.crispstatus.app.media

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.net.Uri
import androidx.annotation.OptIn
import androidx.core.graphics.createBitmap
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.util.UnstableApi
import androidx.media3.transformer.Composition
import androidx.media3.transformer.EditedMediaItem
import androidx.media3.transformer.EditedMediaItemSequence
import com.crispstatus.app.data.OutputItem
import com.crispstatus.app.data.OutputStore
import com.crispstatus.app.diag.AppLog
import com.crispstatus.app.domain.StatusSpec
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException
import kotlin.math.max
import kotlin.math.min

/**
 * Photo as video: a 720×1280 portrait still clip with no sound (CLAUDE.md 5.6 B). The photo is
 * first drawn onto the exact output frame (fitted with black bars, or filled and cropped) as a
 * lossless PNG, then Media3's image input turns it into H.264.
 */
@OptIn(UnstableApi::class)
class PhotoToVideo(
    private val context: Context,
    private val runner: TransformerRunner,
    private val probe: MediaProbe,
    private val store: OutputStore,
) {
    suspend fun toVideo(
        uri: Uri,
        output: File,
        seconds: Int,
        fill: Boolean,
        label: String,
        onProgress: (Float) -> Unit,
    ): OutputItem {
        val frame = File(store.workDir, output.nameWithoutExtension + "_frame.png")
        try {
            withContext(Dispatchers.Default) { renderFrame(uri, fill, frame) }
            val mediaItem = MediaItem.Builder()
                .setUri(Uri.fromFile(frame))
                .setMimeType(MimeTypes.IMAGE_PNG)
                .setImageDurationMs(seconds * 1000L)
                .build()
            val edited = EditedMediaItem.Builder(mediaItem)
                .setFrameRate(StatusSpec.TARGET_FPS.toInt())
                .build()
            val composition = Composition.Builder(EditedMediaItemSequence.withVideoFrom(listOf(edited))).build()
            AppLog.i("$label: ${seconds}s still video, fill $fill")
            runner.export(composition, output, StatusSpec.PHOTO_AS_VIDEO_BPS, audioBps = null, onProgress)
        } finally {
            frame.delete()
        }
        val info = probe.probe(Uri.fromFile(output))
        return OutputItem(
            file = output,
            mimeType = "video/mp4",
            label = label,
            sizeBytes = output.length(),
            durationMs = info.durationMs,
            videoBitrateBps = info.videoBitrateBps,
            width = info.displayWidth,
            height = info.displayHeight,
            overBudget = false,
        )
    }

    private fun renderFrame(uri: Uri, fill: Boolean, target: File) {
        val frameWidth = StatusSpec.PHOTO_AS_VIDEO_WIDTH
        val frameHeight = StatusSpec.PHOTO_AS_VIDEO_HEIGHT
        val scaleFor = { width: Int, height: Int ->
            val x = frameWidth.toDouble() / width
            val y = frameHeight.toDouble() / height
            if (fill) max(x, y) else min(x, y)
        }
        val photo = BitmapLoader.decode(context, uri, scaleFor)
        val frame = createBitmap(frameWidth, frameHeight)
        try {
            // Usually ~1 after decoding; above 1 only for photos smaller than the frame.
            val scale = scaleFor(photo.width, photo.height).toFloat()
            val width = photo.width * scale
            val height = photo.height * scale
            val left = (frameWidth - width) / 2
            val top = (frameHeight - height) / 2
            Canvas(frame).apply {
                drawColor(Color.BLACK)
                drawBitmap(photo, null, RectF(left, top, left + width, top + height), Paint(Paint.FILTER_BITMAP_FLAG))
            }
            target.outputStream().use { stream ->
                if (!frame.compress(Bitmap.CompressFormat.PNG, 100, stream)) throw IOException("Frame encoding failed")
            }
        } finally {
            photo.recycle()
            frame.recycle()
        }
    }
}
