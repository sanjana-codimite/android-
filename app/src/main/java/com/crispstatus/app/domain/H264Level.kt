package com.crispstatus.app.domain

import kotlin.math.max
import kotlin.math.roundToInt
import kotlin.math.sqrt

/**
 * H.264 levels from ITU-T H.264 Table A-1, the ones phone video uses, lowest first. The encoder is
 * asked for the lowest level that fits the output, so every phone that can play it will.
 * [maxKbps] is MaxBR for the Baseline and Main profiles.
 */
enum class H264Level(
    val label: String,
    val maxMacroblocksPerSecond: Long,
    val maxFrameMacroblocks: Int,
    val maxKbps: Long,
) {
    L3_1("3.1", 108_000, 3_600, 14_000),
    L3_2("3.2", 216_000, 5_120, 20_000),
    L4("4", 245_760, 8_192, 20_000),
    L4_1("4.1", 245_760, 8_192, 50_000),
    L4_2("4.2", 522_240, 8_704, 50_000),
    L5("5", 589_824, 22_080, 135_000),
    L5_1("5.1", 983_040, 36_864, 240_000),
    L5_2("5.2", 2_073_600, 36_864, 240_000),
    ;

    companion object {
        private const val MACROBLOCK_PX = 16

        /** The lowest level for this frame size, frame rate and bitrate; null when none fits. */
        fun lowestFor(width: Int, height: Int, fps: Float, bitrateBps: Int): H264Level? {
            val widthMb = (width + MACROBLOCK_PX - 1) / MACROBLOCK_PX
            val heightMb = (height + MACROBLOCK_PX - 1) / MACROBLOCK_PX
            val frameMb = widthMb * heightMb
            val mbPerSecond = frameMb.toLong() * max(1, fps.roundToInt())
            return entries.firstOrNull { level ->
                // Table A-1 also limits each side to sqrt(8 × MaxFS) macroblocks.
                val maxSideMb = sqrt(8.0 * level.maxFrameMacroblocks)
                frameMb <= level.maxFrameMacroblocks &&
                    max(widthMb, heightMb) <= maxSideMb &&
                    mbPerSecond <= level.maxMacroblocksPerSecond &&
                    bitrateBps <= level.maxKbps * 1000
            }
        }
    }
}
