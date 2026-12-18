package com.crispstatus.app.domain

/** What the Quality lab exports (CLAUDE.md Phase 8). Defaults come from [StatusSpec]. */
data class LabSettings(
    val bitratesKbps: List<Int> = StatusSpec.LAB_LADDER_KBPS,
    val clipSeconds: Int = StatusSpec.LAB_CLIP_SECONDS,
    val lengthTestKbps: Int = StatusSpec.LAB_LENGTH_TEST_KBPS,
    val lengthTestSeconds: List<Int> = StatusSpec.LAB_LENGTH_TEST_SECONDS,
    val fps: Int = StatusSpec.TARGET_FPS.toInt(),
    val denoise: Boolean = false,
    val exactFrame: Boolean = false,
)

/** One file of the ladder. [name] is the file's name without ".mp4", for example "L3_720p_1500k". */
data class LadderVariant(
    val name: String,
    val videoBps: Int,
    val durationMs: Long,
    val frame: FrameSize,
    val fps: Int,
    val denoise: Boolean,
    val exactFrame: Boolean,
)

data class LadderPlan(val variants: List<LadderVariant>, val skipped: List<String>)

/** Plans the ladder for one clip. Pure Kotlin, unit-tested. */
object LadderPlanner {
    // A clip a fraction shorter than a length test (container rounding) still counts as that long.
    private const val LENGTH_TOLERANCE_MS = 500L

    fun plan(srcWidth: Int, srcHeight: Int, srcDurationMs: Long, settings: LabSettings, maxStatusSeconds: Int): LadderPlan {
        val mode = if (settings.exactFrame) FrameMode.EXACT_16_9 else FrameMode.KEEP_SHAPE
        val frame = FramePlanner.plan(srcWidth, srcHeight, StatusSpec.LAB_SHORT_SIDE_PX, mode)
        val shortSide = minOf(frame.width, frame.height)
        val suffix = buildString {
            if (settings.fps != StatusSpec.TARGET_FPS.toInt()) append("_${settings.fps}fps")
            if (settings.denoise) append("_dn")
            if (settings.exactFrame) append("_exact")
        }
        val variants = mutableListOf<LadderVariant>()
        val skipped = mutableListOf<String>()
        fun add(kbps: Int, durationMs: Long, lengthTag: String) {
            val name = "L${variants.size + 1}_${shortSide}p_${kbps}k$lengthTag$suffix"
            variants += LadderVariant(name, kbps * 1000, durationMs, frame, settings.fps, settings.denoise, settings.exactFrame)
        }
        val clipMs = minOf(settings.clipSeconds * 1000L, srcDurationMs)
        settings.bitratesKbps.forEach { add(it, clipMs, "") }
        settings.lengthTestSeconds.forEach { seconds ->
            val wantedMs = seconds * 1000L
            when {
                seconds > maxStatusSeconds -> skipped += "${seconds}s version: longer than one status ($maxStatusSeconds s)"
                srcDurationMs + LENGTH_TOLERANCE_MS < wantedMs ->
                    skipped += "${seconds}s version: the clip is only ${srcDurationMs / 1000} s long"
                else -> add(settings.lengthTestKbps, minOf(wantedMs, srcDurationMs), "_${seconds}s")
            }
        }
        return LadderPlan(variants, skipped)
    }
}
