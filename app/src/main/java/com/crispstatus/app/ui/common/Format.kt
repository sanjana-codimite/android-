package com.crispstatus.app.ui.common

import java.util.Locale

private const val MB = 1024.0 * 1024.0

fun formatMegabytes(bytes: Long): String = String.format(Locale.US, "%.1f MB", bytes / MB)

fun formatMbps(bps: Int): String = String.format(Locale.US, "%.1f Mbps", bps / 1_000_000.0)

fun formatKbps(bps: Int): String = "${bps / 1000} kbps"

fun formatFps(fps: Float): String = String.format(Locale.US, "%.2f fps", fps)

/** 75_400 ms → "1:15". */
fun formatDuration(ms: Long): String {
    val totalSeconds = ms / 1000
    return String.format(Locale.US, "%d:%02d", totalSeconds / 60, totalSeconds % 60)
}

/** 75_400 ms → "1:15.4", for exact lengths in the Inspector and trim slider. */
fun formatDurationPrecise(ms: Long): String {
    val totalSeconds = ms / 1000
    return String.format(Locale.US, "%d:%02d.%d", totalSeconds / 60, totalSeconds % 60, (ms % 1000) / 100)
}

/** Friendly name for a codec MIME type, with the MIME type kept for calibration. */
fun codecName(mime: String?): String {
    if (mime == null) return "Unknown"
    val name = when (mime.lowercase(Locale.US)) {
        "video/avc" -> "H.264"
        "video/hevc" -> "H.265 (HEVC)"
        "video/av01" -> "AV1"
        "video/x-vnd.on2.vp9" -> "VP9"
        "video/x-vnd.on2.vp8" -> "VP8"
        "video/dolby-vision" -> "Dolby Vision"
        "video/mp4v-es" -> "MPEG-4"
        "video/3gpp" -> "H.263"
        "audio/mp4a-latm" -> "AAC"
        "audio/opus" -> "Opus"
        "audio/vorbis" -> "Vorbis"
        "audio/mpeg" -> "MP3"
        "audio/3gpp", "audio/amr-wb" -> "AMR"
        "audio/ac3" -> "AC-3"
        "audio/eac3" -> "E-AC-3"
        "image/jpeg" -> "JPEG"
        "image/png" -> "PNG"
        "image/webp" -> "WebP"
        "image/heif", "image/heic" -> "HEIF"
        "image/avif" -> "AVIF"
        "image/gif" -> "GIF"
        else -> return mime
    }
    return "$name ($mime)"
}
