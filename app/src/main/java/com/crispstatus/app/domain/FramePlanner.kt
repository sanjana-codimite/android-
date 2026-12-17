package com.crispstatus.app.domain

import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

enum class FrameMode { KEEP_SHAPE, FIT_9_16 }

data class FrameSize(val width: Int, val height: Int) {
    override fun toString() = "${width}×$height"
}

/** Output size and frame rate rules (CLAUDE.md 5.2). Pure Kotlin, unit-tested. */
object FramePlanner {

    /**
     * The output frame for a source of [srcWidth]×[srcHeight] (as displayed, rotation applied).
     * Never upscales, keeps the aspect ratio in [FrameMode.KEEP_SHAPE], and returns even sizes.
     * [FrameMode.FIT_9_16] returns a portrait 9:16 frame; the video is letterboxed inside it.
     */
    fun plan(srcWidth: Int, srcHeight: Int, maxShortSide: Int, mode: FrameMode): FrameSize {
        require(srcWidth > 0 && srcHeight > 0) { "Source size must be positive" }
        val srcShort = min(srcWidth, srcHeight)
        return when (mode) {
            FrameMode.KEEP_SHAPE -> {
                val scale = min(1.0, maxShortSide.toDouble() / srcShort)
                FrameSize(even(srcWidth * scale), even(srcHeight * scale))
            }
            FrameMode.FIT_9_16 -> {
                // The frame's width is at most the source's short side, so the video never grows.
                val width = even(min(maxShortSide, srcShort).toDouble())
                val height = even(width.toDouble() * StatusSpec.STATUS_ASPECT_HEIGHT / StatusSpec.STATUS_ASPECT_WIDTH)
                FrameSize(width, height)
            }
        }
    }

    /** True when the source runs faster than [maxFps] and frames must be dropped. Never raises fps. */
    fun needsFrameDrop(srcFps: Float?, maxFps: Int): Boolean =
        srcFps != null && srcFps > maxFps + FPS_TOLERANCE

    // Containers report 30 fps as e.g. 30.02; don't drop frames for that.
    private const val FPS_TOLERANCE = 0.5f

    private fun even(value: Double): Int = max(2, value.roundToInt() / 2 * 2)
}
