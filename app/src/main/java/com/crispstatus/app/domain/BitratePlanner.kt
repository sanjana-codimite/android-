package com.crispstatus.app.domain

import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToLong

data class BitratePlan(
    val videoBps: Int,
    val audioBps: Int,
    val estimatedBytes: Long,
    /** True when the video bitrate falls below [StatusSpec.MIN_USEFUL_VIDEO_BPS]. */
    val tooLongForQuality: Boolean,
) {
    val warning: String? get() = if (tooLongForQuality) BitratePlanner.LONG_PART_WARNING else null
}

/** Picks the video bitrate for one status part (CLAUDE.md 5.3). Pure Kotlin, unit-tested. */
object BitratePlanner {
    const val LONG_PART_WARNING = "This part is long. Split mode will look sharper."

    // Floor so a tiny budget override can't produce a zero or negative bitrate.
    private const val MIN_ENCODER_BPS = 100_000

    fun plan(partDurationMs: Long, hasAudio: Boolean, maxVideoBps: Int, limits: Limits): BitratePlan {
        val seconds = max(partDurationMs, 1L) / 1000.0
        val budgetBits = limits.sizeBudgetBytes * 8 * StatusSpec.SIZE_SAFETY_FACTOR
        val audioBps = if (hasAudio) limits.audioBitrateBps else 0
        val sizeLimitBps = budgetBits / seconds - audioBps
        val videoBps = max(MIN_ENCODER_BPS.toDouble(), min(maxVideoBps.toDouble(), sizeLimitBps)).toInt()
        return BitratePlan(
            videoBps = videoBps,
            audioBps = audioBps,
            estimatedBytes = ((videoBps.toLong() + audioBps) * seconds / 8).roundToLong(),
            tooLongForQuality = videoBps < StatusSpec.MIN_USEFUL_VIDEO_BPS,
        )
    }
}
