package com.crispstatus.app.media

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.net.Uri
import androidx.core.graphics.createBitmap
import com.crispstatus.app.data.OutputItem
import com.crispstatus.app.domain.StatusSpec
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException
import kotlin.math.max

/** Photo as image: a clean JPEG the right way up, long side ≤ PHOTO_LONG_SIDE_PX (CLAUDE.md 5.6 A). */
class PhotoOptimizer(private val context: Context) {

    suspend fun toJpeg(uri: Uri, output: File, label: String): OutputItem = withContext(Dispatchers.Default) {
        val longSide = StatusSpec.PHOTO_LONG_SIDE_PX.toDouble()
        val decoded = BitmapLoader.decode(context, uri) { width, height -> longSide / max(width, height) }
        // JPEG has no transparency: put transparent PNG/WebP areas on white instead of black.
        val bitmap = if (decoded.hasAlpha()) flattenOnWhite(decoded) else decoded
        try {
            // Bitmap.compress writes no EXIF at all, so location and other metadata never reach the
            // output. The rotation is already in the pixels.
            output.outputStream().use { stream ->
                if (!bitmap.compress(Bitmap.CompressFormat.JPEG, StatusSpec.PHOTO_JPEG_QUALITY, stream)) {
                    throw IOException("JPEG encoding failed")
                }
            }
            OutputItem(
                file = output,
                mimeType = "image/jpeg",
                label = label,
                sizeBytes = output.length(),
                durationMs = null,
                videoBitrateBps = null,
                width = bitmap.width,
                height = bitmap.height,
                overBudget = false,
            )
        } finally {
            bitmap.recycle()
        }
    }

    private fun flattenOnWhite(source: Bitmap): Bitmap {
        val flat = createBitmap(source.width, source.height)
        Canvas(flat).apply {
            drawColor(Color.WHITE)
            drawBitmap(source, 0f, 0f, null)
        }
        source.recycle()
        return flat
    }
}
