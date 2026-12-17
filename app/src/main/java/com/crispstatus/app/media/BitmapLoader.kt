package com.crispstatus.app.media

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ColorSpace
import android.graphics.ImageDecoder
import android.graphics.Matrix
import android.net.Uri
import android.os.Build
import androidx.annotation.RequiresApi
import androidx.exifinterface.media.ExifInterface
import com.crispstatus.app.diag.AppLog
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Decodes photos the right way up, downsampled while decoding (so 50 MP+ photos don't run out of
 * memory), in sRGB (WhatsApp ignores wide-gamut colour profiles).
 */
object BitmapLoader {

    /**
     * Decodes [uri] with its EXIF orientation applied. [scaleFor] gets the displayed width and
     * height and returns the wanted scale; decoding never upscales (scales above 1 are capped).
     */
    fun decode(context: Context, uri: Uri, scaleFor: (width: Int, height: Int) -> Double): Bitmap {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            try {
                return decodeWithImageDecoder(context, uri, scaleFor)
            } catch (e: Exception) {
                AppLog.w("ImageDecoder failed, trying BitmapFactory", e)
            }
        }
        return decodeWithBitmapFactory(context, uri, scaleFor)
    }

    @RequiresApi(Build.VERSION_CODES.P)
    private fun decodeWithImageDecoder(context: Context, uri: Uri, scaleFor: (Int, Int) -> Double): Bitmap {
        val source = ImageDecoder.createSource(context.contentResolver, uri)
        // ImageDecoder applies the EXIF orientation itself, and info.size is the displayed size.
        // Even if it weren't, the scale is the same for both sides, so the result keeps its shape.
        return ImageDecoder.decodeBitmap(source) { decoder, info, _ ->
            decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE // drawn and compressed on the CPU
            decoder.setTargetColorSpace(ColorSpace.get(ColorSpace.Named.SRGB))
            val width = info.size.width
            val height = info.size.height
            val scale = min(1.0, scaleFor(width, height))
            if (scale < 1.0) {
                decoder.setTargetSize(max(1, (width * scale).roundToInt()), max(1, (height * scale).roundToInt()))
            }
        }
    }

    private fun decodeWithBitmapFactory(context: Context, uri: Uri, scaleFor: (Int, Int) -> Double): Bitmap {
        val resolver = context.contentResolver
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
        val rawWidth = bounds.outWidth
        val rawHeight = bounds.outHeight
        if (rawWidth <= 0 || rawHeight <= 0) {
            throw UnsupportedMediaException("This phone can't read this photo's format.")
        }
        val orientation = try {
            resolver.openInputStream(uri)?.use {
                ExifInterface(it).getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)
            } ?: ExifInterface.ORIENTATION_NORMAL
        } catch (_: Exception) {
            ExifInterface.ORIENTATION_NORMAL
        }
        val swapsSides = orientation in SWAPPING_ORIENTATIONS
        val scale = min(1.0, if (swapsSides) scaleFor(rawHeight, rawWidth) else scaleFor(rawWidth, rawHeight))

        var sampleSize = 1
        while (sampleSize * 2 <= 1.0 / scale) sampleSize *= 2
        val options = BitmapFactory.Options().apply {
            inSampleSize = sampleSize
            inPreferredColorSpace = ColorSpace.get(ColorSpace.Named.SRGB)
        }
        val decoded = resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, options) }
            ?: throw UnsupportedMediaException("This phone can't read this photo's format.")

        val targetWidth = max(1, (rawWidth * scale).roundToInt())
        val targetHeight = max(1, (rawHeight * scale).roundToInt())
        val matrix = Matrix().apply {
            setScale(targetWidth.toFloat() / decoded.width, targetHeight.toFloat() / decoded.height)
            applyExifOrientation(orientation)
        }
        if (matrix.isIdentity) return decoded
        val result = Bitmap.createBitmap(decoded, 0, 0, decoded.width, decoded.height, matrix, true)
        if (result != decoded) decoded.recycle()
        return result
    }

    private val SWAPPING_ORIENTATIONS = setOf(
        ExifInterface.ORIENTATION_TRANSPOSE,
        ExifInterface.ORIENTATION_ROTATE_90,
        ExifInterface.ORIENTATION_TRANSVERSE,
        ExifInterface.ORIENTATION_ROTATE_270,
    )

    private fun Matrix.applyExifOrientation(orientation: Int) {
        when (orientation) {
            ExifInterface.ORIENTATION_FLIP_HORIZONTAL -> postScale(-1f, 1f)
            ExifInterface.ORIENTATION_ROTATE_180 -> postRotate(180f)
            ExifInterface.ORIENTATION_FLIP_VERTICAL -> {
                postRotate(180f)
                postScale(-1f, 1f)
            }
            ExifInterface.ORIENTATION_TRANSPOSE -> {
                postRotate(90f)
                postScale(-1f, 1f)
            }
            ExifInterface.ORIENTATION_ROTATE_90 -> postRotate(90f)
            ExifInterface.ORIENTATION_TRANSVERSE -> {
                postRotate(-90f)
                postScale(-1f, 1f)
            }
            ExifInterface.ORIENTATION_ROTATE_270 -> postRotate(-90f)
        }
    }
}
