package com.crispstatus.app.domain

import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

enum class FrameMode(val label: String) {
    KEEP_SHAPE("Keep shape"),
    FIT_9_16("Fit 9:16"),

    /** Exactly 720×1280 (or 1280×720) at 720p, so WhatsApp has nothing left to scale (CLAUDE.md Phase 8). */
    EXACT_16_9("Exact 16:9"),
}

data class FrameSize(val width: Int, val height: Int) {
    override fun toString() = "${width}×$height"
}

/** Output size and frame rate rules (CLAUDE.md 5.2). Pure Kotlin, unit-tested. */
object FramePlanner {

    /**
     * The output frame for a source of [srcWidth]×[srcHeight] (as displayed, rotation applied).
     * Never upscales, keeps the aspect ratio in [FrameMode.KEEP_SHAPE], and returns even sizes.
     * [FrameMode.FIT_9_16] returns a portrait 9:16 frame; [FrameMode.EXACT_16_9] a 16:9 frame in the
     * source's orientation. The video is letterboxed inside both.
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
            FrameMode.EXACT_16_9 -> {
                val short = even(min(maxShortSide, srcShort).toDouble())
                val long = even(short.toDouble() * StatusSpec.STATUS_ASPECT_HEIGHT / StatusSpec.STATUS_ASPECT_WIDTH)
                if (srcWidth > srcHeight) FrameSize(long, short) else FrameSize(short, long)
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
