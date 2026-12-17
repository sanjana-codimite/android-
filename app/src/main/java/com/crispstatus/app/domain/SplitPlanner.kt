package com.crispstatus.app.domain

import kotlin.math.min

data class Part(val startMs: Long, val endMs: Long) {
    val durationMs: Long get() = endMs - startMs
}

sealed interface SplitPlan {
    data class Parts(val parts: List<Part>) : SplitPlan

    /** Full length mode only: the range is longer than one status. */
    data class TooLong(val rangeMs: Long, val maxMs: Long) : SplitPlan

    data object Empty : SplitPlan
}

/** Cuts a trimmed range into status parts (CLAUDE.md 5.4). Pure Kotlin, unit-tested. */
object SplitPlanner {
    /** Durations this close to a limit count as equal (slider and container rounding). */
    const val EDGE_TOLERANCE_MS = 1L

    /** One part when the range fits in one status, otherwise [SplitPlan.TooLong]. */
    fun fullLength(startMs: Long, endMs: Long, maxStatusSeconds: Int): SplitPlan {
        val rangeMs = endMs - startMs
        val maxMs = maxStatusSeconds * 1000L
        return when {
            rangeMs <= 0 -> SplitPlan.Empty
            rangeMs > maxMs + EDGE_TOLERANCE_MS -> SplitPlan.TooLong(rangeMs, maxMs)
            else -> SplitPlan.Parts(listOf(Part(startMs, endMs)))
        }
    }

    /**
     * Fixed-length parts of [segmentSeconds] (capped at one status). A last part shorter than
     * [StatusSpec.MIN_LAST_PART_SECONDS] merges into the previous part when the merged part still
     * fits in one status; otherwise it stays a separate part.
     */
    fun split(startMs: Long, endMs: Long, segmentSeconds: Int, maxStatusSeconds: Int): SplitPlan {
        if (endMs - startMs <= 0) return SplitPlan.Empty
        val maxMs = maxStatusSeconds * 1000L
        val segmentMs = min(segmentSeconds * 1000L, maxMs)
        require(segmentMs > 0) { "Segment length must be positive" }

        val parts = mutableListOf<Part>()
        var start = startMs
        while (start < endMs) {
            val end = min(start + segmentMs, endMs)
            parts += Part(start, end)
            start = end
        }

        if (parts.size >= 2) {
            val tail = parts.last()
            val previous = parts[parts.size - 2]
            val mergedMs = tail.endMs - previous.startMs
            val tailIsShort = tail.durationMs < StatusSpec.MIN_LAST_PART_SECONDS * 1000L
            if (tailIsShort && mergedMs <= maxMs + EDGE_TOLERANCE_MS) {
                parts.removeAt(parts.size - 1)
                parts[parts.size - 1] = Part(previous.startMs, tail.endMs)
            }
        }
        return SplitPlan.Parts(parts)
    }
}
