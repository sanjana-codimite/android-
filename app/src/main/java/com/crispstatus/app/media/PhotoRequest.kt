package com.crispstatus.app.media

import android.net.Uri
import com.crispstatus.app.domain.StatusSpec

enum class PhotoMode { IMAGE, VIDEO }

/** One or more photos, each made into its own JPEG or still clip (no slideshow). */
data class PhotoRequest(
    val uris: List<Uri>,
    val mode: PhotoMode,
    val videoSeconds: Int,
    /** Photo as video: fill the frame and crop, instead of fitting with black bars. */
    val fill: Boolean,
) {
    val estimatedBytes: Long
        get() = uris.size * when (mode) {
            PhotoMode.IMAGE -> JPEG_ESTIMATE_BYTES
            PhotoMode.VIDEO -> StatusSpec.PHOTO_AS_VIDEO_BPS.toLong() * videoSeconds / 8 + FRAME_ESTIMATE_BYTES
        }

    private companion object {
        const val JPEG_ESTIMATE_BYTES = 3L * 1024 * 1024
        const val FRAME_ESTIMATE_BYTES = 4L * 1024 * 1024
    }
}
