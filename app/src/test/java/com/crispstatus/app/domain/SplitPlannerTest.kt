package com.crispstatus.app.domain

import org.junit.Assert.assertEquals
import org.junit.Test

class SplitPlannerTest {
    private val max = StatusSpec.MAX_STATUS_SECONDS

    private fun parts(vararg bounds: Pair<Long, Long>) =
        SplitPlan.Parts(bounds.map { (start, end) -> Part(start, end) })

    @Test
    fun `0 to 30 s is one part in both modes`() {
        assertEquals(parts(0L to 30_000L), SplitPlanner.fullLength(0, 30_000, max))
        assertEquals(parts(0L to 30_000L), SplitPlanner.split(0, 30_000, 30, max))
    }

    @Test
    fun `exactly 90 s is one part`() {
        assertEquals(parts(0L to 90_000L), SplitPlanner.fullLength(0, 90_000, max))
    }

    @Test
    fun `91 s is too long for full length mode`() {
        assertEquals(SplitPlan.TooLong(91_000, 90_000), SplitPlanner.fullLength(0, 91_000, max))
    }

    @Test
    fun `91 s with 30 s parts merges the 1 s tail`() {
        assertEquals(
            parts(0L to 30_000L, 30_000L to 60_000L, 60_000L to 91_000L),
            SplitPlanner.split(0, 91_000, 30, max),
        )
    }

    @Test
    fun `125 s with 30 s parts keeps the 5 s tail`() {
        assertEquals(
            parts(0L to 30_000L, 30_000L to 60_000L, 60_000L to 90_000L, 90_000L to 120_000L, 120_000L to 125_000L),
            SplitPlanner.split(0, 125_000, 30, max),
        )
    }

    @Test
    fun `2 minutes with 30 s parts gives 4 parts in order`() {
        assertEquals(
            parts(0L to 30_000L, 30_000L to 60_000L, 60_000L to 90_000L, 90_000L to 120_000L),
            SplitPlanner.split(0, 120_000, 30, max),
        )
    }

    @Test
    fun `2 s tail merges when the merged part fits in one status`() {
        assertEquals(parts(0L to 30_000L, 30_000L to 62_000L), SplitPlanner.split(0, 62_000, 30, max))
    }

    @Test
    fun `2 s tail stays separate when merging would pass the status limit`() {
        assertEquals(
            parts(0L to 90_000L, 90_000L to 180_000L, 180_000L to 182_000L),
            SplitPlanner.split(0, 182_000, 90, max),
        )
    }

    @Test
    fun `1 ms over the limit counts as rounding in full length mode`() {
        assertEquals(parts(0L to 90_001L), SplitPlanner.fullLength(0, 90_001, max))
        assertEquals(SplitPlan.TooLong(90_002, 90_000), SplitPlanner.fullLength(0, 90_002, max))
    }

    @Test
    fun `1 ms tail is absorbed in split mode`() {
        assertEquals(parts(0L to 30_000L, 30_000L to 60_001L), SplitPlanner.split(0, 60_001, 30, max))
        assertEquals(parts(0L to 90_000L, 90_000L to 180_001L), SplitPlanner.split(0, 180_001, 90, max))
    }

    @Test
    fun `trimmed start is respected`() {
        assertEquals(
            parts(5_000L to 35_000L, 35_000L to 65_000L, 65_000L to 70_000L),
            SplitPlanner.split(5_000, 70_000, 30, max),
        )
    }

    @Test
    fun `segment longer than one status is capped`() {
        assertEquals(
            parts(0L to 90_000L, 90_000L to 180_000L, 180_000L to 200_000L),
            SplitPlanner.split(0, 200_000, 120, max),
        )
    }

    @Test
    fun `empty range has no parts`() {
        assertEquals(SplitPlan.Empty, SplitPlanner.fullLength(10, 10, max))
        assertEquals(SplitPlan.Empty, SplitPlanner.split(10, 5, 30, max))
    }

    @Test
    fun `overridden status length is used`() {
        assertEquals(SplitPlan.TooLong(61_000, 60_000), SplitPlanner.fullLength(0, 61_000, 60))
    }
}
