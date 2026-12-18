package com.crispstatus.app.media

import android.content.ContentResolver
import android.content.Context
import android.graphics.BitmapFactory
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Build
import android.provider.OpenableColumns
import android.webkit.MimeTypeMap
import androidx.exifinterface.media.ExifInterface
import com.crispstatus.app.domain.FileStats
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.security.MessageDigest
import kotlin.math.max

enum class MediaKind { VIDEO, IMAGE }

/** What the probe found. [width]/[height] are the stored size, before [rotationDegrees] is applied. */
data class MediaInfo(
    val displayName: String,
    val kind: MediaKind,
    val containerMime: String?,
    /** Video codec MIME for videos, image format MIME for images. */
    val codecMime: String?,
    val audioCodecMime: String?,
    val width: Int,
    val height: Int,
    val rotationDegrees: Int,
    val durationMs: Long?,
    val fps: Float?,
    val videoBitrateBps: Int?,
    val audioBitrateBps: Int?,
    val sizeBytes: Long?,
    /** Null for images. */
    val isHdr: Boolean?,
    /** H.264 profile and level, for example "Main, level 3.1". Null for other codecs and images. */
    val videoProfile: String? = null,
    /** MP4 index before the media data. Null when unknown or not an MP4. */
    val fastStart: Boolean? = null,
    val audioChannels: Int? = null,
    val audioSampleRateHz: Int? = null,
) {
    val displayWidth: Int get() = if (rotationDegrees % 180 == 0) width else height
    val displayHeight: Int get() = if (rotationDegrees % 180 == 0) height else width
    val hasAudio: Boolean get() = audioCodecMime != null
}

private const val CSD_0 = "csd-0"
private const val HASH_BUFFER_BYTES = 64 * 1024
private val MP4_CONTAINERS = setOf("video/mp4", "video/quicktime", "video/3gpp")

class UnsupportedMediaException(message: String, cause: Throwable? = null) : Exception(message, cause)

/** Reads size, rotation, duration, fps, bitrates, codecs, HDR and file size of a video or image. */
class MediaProbe(private val context: Context) {
    private val resolver: ContentResolver get() = context.contentResolver

    suspend fun probe(uri: Uri): MediaInfo = withContext(Dispatchers.IO) {
        val (name, size) = nameAndSize(uri)
        val mime = mimeType(uri)
        try {
            if (mime?.startsWith("image/") == true) probeImage(uri, name, size, mime) else probeVideo(uri, name, size)
        } catch (e: UnsupportedMediaException) {
            throw e
        } catch (e: Exception) {
            throw UnsupportedMediaException("Can't read \"$name\". Try a different file.", e)
        }
    }

    private fun probeVideo(uri: Uri, name: String, size: Long?): MediaInfo {
        var videoTrack = -1
        var audioTrack = -1
        var videoFormat: MediaFormat? = null
        var audioFormat: MediaFormat? = null
        val extractor = MediaExtractor()
        try {
            extractor.setDataSource(context, uri, null)
            for (i in 0 until extractor.trackCount) {
                val format = extractor.getTrackFormat(i)
                val trackMime = format.getString(MediaFormat.KEY_MIME) ?: continue
                if (trackMime.startsWith("video/") && videoFormat == null) {
                    videoTrack = i
                    videoFormat = format
                } else if (trackMime.startsWith("audio/") && audioFormat == null) {
                    audioTrack = i
                    audioFormat = format
                }
            }
        } finally {
            extractor.release()
        }
        val video = videoFormat ?: throw UnsupportedMediaException("\"$name\" has no video track.")

        val meta = readMetadata(uri)
        val durationMs = meta.durationMs ?: video.longOrNull(MediaFormat.KEY_DURATION)?.div(1000)
        val videoStats = scanTrack(uri, videoTrack)
        val audioStats = if (audioTrack >= 0) scanTrack(uri, audioTrack) else null
        val audioBps = audioStats?.bitrateBps(durationMs) ?: audioFormat?.numberOrNull(MediaFormat.KEY_BIT_RATE)?.toInt()
        val videoBps = videoStats?.bitrateBps(durationMs)
            ?: video.numberOrNull(MediaFormat.KEY_BIT_RATE)?.toInt()
            ?: meta.overallBitrateBps?.let { it - (audioBps ?: 0) }
        val transfer = video.numberOrNull(MediaFormat.KEY_COLOR_TRANSFER)?.toInt() ?: meta.colorTransfer
        val codec = video.getString(MediaFormat.KEY_MIME)
        val container = meta.containerMime ?: mimeType(uri)

        return MediaInfo(
            displayName = name,
            kind = MediaKind.VIDEO,
            containerMime = container,
            codecMime = codec,
            audioCodecMime = audioFormat?.getString(MediaFormat.KEY_MIME),
            width = video.getInteger(MediaFormat.KEY_WIDTH),
            height = video.getInteger(MediaFormat.KEY_HEIGHT),
            rotationDegrees = meta.rotationDegrees,
            durationMs = durationMs,
            fps = videoStats?.fps() ?: video.numberOrNull(MediaFormat.KEY_FRAME_RATE)?.toFloat(),
            videoBitrateBps = videoBps,
            audioBitrateBps = audioBps,
            sizeBytes = size,
            isHdr = transfer == MediaFormat.COLOR_TRANSFER_ST2084 ||
                transfer == MediaFormat.COLOR_TRANSFER_HLG ||
                codec == MediaFormat.MIMETYPE_VIDEO_DOLBY_VISION,
            videoProfile = if (codec == MediaFormat.MIMETYPE_VIDEO_AVC) h264Profile(video) else null,
            fastStart = if (container in MP4_CONTAINERS) readFastStart(uri) else null,
            audioChannels = audioFormat?.numberOrNull(MediaFormat.KEY_CHANNEL_COUNT)?.toInt(),
            audioSampleRateHz = audioFormat?.numberOrNull(MediaFormat.KEY_SAMPLE_RATE)?.toInt(),
        )
    }

    /** The probe ([probed] if already done) plus a SHA-256 of the whole file, for the lab's "same file" check. */
    suspend fun fileStats(uri: Uri, probed: MediaInfo? = null): FileStats {
        val info = probed ?: probe(uri)
        val hash = withContext(Dispatchers.IO) { sha256(uri) }
        return FileStats(
            name = info.displayName,
            sizeBytes = info.sizeBytes ?: 0,
            width = info.displayWidth,
            height = info.displayHeight,
            fps = info.fps,
            videoBitrateBps = info.videoBitrateBps,
            audioBitrateBps = info.audioBitrateBps,
            durationMs = info.durationMs,
            codec = info.codecMime,
            profile = info.videoProfile,
            sha256 = hash,
        )
    }

    private fun sha256(uri: Uri): String? = try {
        val digest = MessageDigest.getInstance("SHA-256")
        resolver.openInputStream(uri)?.use { input ->
            val buffer = ByteArray(HASH_BUFFER_BYTES)
            while (true) {
                val read = input.read(buffer)
                if (read < 0) break
                digest.update(buffer, 0, read)
            }
            digest.digest().joinToString("") { "%02x".format(it) }
        }
    } catch (_: Exception) {
        null
    }

    private fun h264Profile(format: MediaFormat): String? {
        if (!format.containsKey(CSD_0)) return null
        val buffer = format.getByteBuffer(CSD_0)?.duplicate() ?: return null
        return Mp4Inspect.h264Profile(ByteArray(buffer.remaining()).also { buffer.get(it) })
    }

    private fun readFastStart(uri: Uri): Boolean? = try {
        resolver.openInputStream(uri)?.use(Mp4Inspect::moovBeforeMdat)
    } catch (_: Exception) {
        null
    }

    private fun probeImage(uri: Uri, name: String, size: Long?, mime: String): MediaInfo {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) {
            throw UnsupportedMediaException("This phone can't read the image format of \"$name\".")
        }
        val rotation = try {
            resolver.openInputStream(uri)?.use { ExifInterface(it).rotationDegrees } ?: 0
        } catch (_: Exception) {
            0
        }
        return MediaInfo(
            displayName = name,
            kind = MediaKind.IMAGE,
            containerMime = mime,
            codecMime = bounds.outMimeType ?: mime,
            audioCodecMime = null,
            width = bounds.outWidth,
            height = bounds.outHeight,
            rotationDegrees = rotation,
            durationMs = null,
            fps = null,
            videoBitrateBps = null,
            audioBitrateBps = null,
            sizeBytes = size,
            isHdr = null,
        )
    }

    private class Metadata(
        val durationMs: Long?,
        val rotationDegrees: Int,
        val containerMime: String?,
        val overallBitrateBps: Int?,
        val colorTransfer: Int?,
    )

    private fun readMetadata(uri: Uri): Metadata {
        val retriever = MediaMetadataRetriever()
        try {
            retriever.setDataSource(context, uri)
            fun read(key: Int) = retriever.extractMetadata(key)
            return Metadata(
                durationMs = read(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull(),
                rotationDegrees = read(MediaMetadataRetriever.METADATA_KEY_VIDEO_ROTATION)?.toIntOrNull() ?: 0,
                containerMime = read(MediaMetadataRetriever.METADATA_KEY_MIMETYPE),
                overallBitrateBps = read(MediaMetadataRetriever.METADATA_KEY_BITRATE)?.toIntOrNull(),
                colorTransfer = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                    read(MediaMetadataRetriever.METADATA_KEY_COLOR_TRANSFER)?.toIntOrNull()
                } else {
                    null
                },
            )
        } finally {
            try {
                retriever.release()
            } catch (_: Exception) {
                // Nothing useful to do if releasing fails.
            }
        }
    }

    /** Sample count, total bytes and time span of one track: the real average bitrate and fps. */
    private class TrackStats(val bytes: Long, val samples: Int, val firstUs: Long, val lastUs: Long) {
        fun fps(): Float? =
            if (samples > 1 && lastUs > firstUs) ((samples - 1) * 1_000_000.0 / (lastUs - firstUs)).toFloat() else null

        fun bitrateBps(durationMs: Long?): Int? {
            val spanMs = durationMs ?: ((lastUs - firstUs) / 1000)
            return if (spanMs > 0) (bytes * 8 * 1000 / spanMs).toInt() else null
        }
    }

    private fun scanTrack(uri: Uri, track: Int): TrackStats? {
        // MediaExtractor.getSampleSize() needs API 28. Older phones fall back to container values.
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.P || track < 0) return null
        val extractor = MediaExtractor()
        return try {
            extractor.setDataSource(context, uri, null)
            extractor.selectTrack(track)
            var bytes = 0L
            var samples = 0
            var firstUs = -1L
            var lastUs = -1L
            while (true) {
                val sampleSize = extractor.sampleSize
                if (sampleSize < 0) break
                val timeUs = extractor.sampleTime
                if (firstUs < 0) firstUs = timeUs
                lastUs = max(lastUs, timeUs)
                bytes += sampleSize
                samples++
                if (!extractor.advance()) break
            }
            if (samples > 0) TrackStats(bytes, samples, firstUs, lastUs) else null
        } catch (_: Exception) {
            null
        } finally {
            extractor.release()
        }
    }

    private fun mimeType(uri: Uri): String? =
        if (uri.scheme == ContentResolver.SCHEME_CONTENT) {
            resolver.getType(uri)
        } else {
            MimeTypeMap.getSingleton().getMimeTypeFromExtension(MimeTypeMap.getFileExtensionFromUrl(uri.toString()))
        }

    private fun nameAndSize(uri: Uri): Pair<String, Long?> {
        if (uri.scheme == ContentResolver.SCHEME_FILE) {
            val file = File(requireNotNull(uri.path))
            return file.name to file.length()
        }
        var name: String? = null
        var size: Long? = null
        try {
            resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE), null, null, null)
                ?.use { cursor ->
                    if (cursor.moveToFirst()) {
                        if (!cursor.isNull(0)) name = cursor.getString(0)
                        if (!cursor.isNull(1)) size = cursor.getLong(1)
                    }
                }
            if (size == null) {
                size = resolver.openFileDescriptor(uri, "r")?.use { it.statSize.takeIf { s -> s >= 0 } }
            }
        } catch (_: Exception) {
            // Name and size are nice to have; the probe still works without them.
        }
        return (name ?: uri.lastPathSegment ?: "file") to size
    }
}

private fun MediaFormat.longOrNull(key: String): Long? = if (containsKey(key)) getLong(key) else null

/** Some keys (frame rate) are stored as an Integer by one extractor and a Float by another. */
private fun MediaFormat.numberOrNull(key: String): Number? {
    if (!containsKey(key)) return null
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) return getNumber(key)
    return try {
        getInteger(key)
    } catch (_: ClassCastException) {
        try {
            getFloat(key)
        } catch (_: ClassCastException) {
            null
        }
    }
}
