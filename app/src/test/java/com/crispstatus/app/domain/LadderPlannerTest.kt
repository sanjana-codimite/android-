package com.crispstatus.app.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class LadderPlannerTest {
    private fun plan(durationMs: Long, settings: LabSettings = LabSettings(), width: Int = 1080, height: Int = 1920) =
        LadderPlanner.plan(width, height, durationMs, settings, maxStatusSeconds = 90)

    @Test
    fun `default ladder from a long clip`() {
        val plan = plan(75_000)
        assertEquals(
            listOf(
                "L1_720p_800k", "L2_720p_1000k", "L3_720p_1500k", "L4_720p_2000k", "L5_720p_2500k",
                "L6_720p_3500k", "L7_720p_1500k_30s", "L8_720p_1500k_60s",
            ),
            plan.variants.map { it.name },
        )
        assertEquals(List(6) { 15_000L } + listOf(30_000L, 60_000L), plan.variants.map { it.durationMs })
        assertEquals(listOf(800_000, 1_000_000, 1_500_000, 2_000_000, 2_500_000, 3_500_000, 1_500_000, 1_500_000),
            plan.variants.map { it.videoBps })
        assertTrue(plan.variants.all { it.frame == FrameSize(720, 1280) && it.fps == 30 })
        assertTrue(plan.skipped.isEmpty())
    }

    @Test
    fun `a short clip skips the length tests it can't fill`() {
        val plan = plan(20_000)
        assertEquals(6, plan.variants.size)
        assertEquals(
            listOf("30s version: the clip is only 20 s long", "60s version: the clip is only 20 s long"),
            plan.skipped,
        )
        assertEquals(10_000L, plan(10_000).variants.first().durationMs)
    }

    @Test
    fun `a clip a fraction short still gets the length test`() {
        val plan = plan(59_700)
        assertEquals("L8_720p_1500k_60s", plan.variants.last().name)
        assertEquals(59_700L, plan.variants.last().durationMs)
    }

    @Test
    fun `length tests longer than one status are skipped`() {
        val plan = plan(200_000, LabSettings(lengthTestSeconds = listOf(120)))
        assertEquals(listOf("120s version: longer than one status (90 s)"), plan.skipped)
    }

    @Test
    fun `options are part of the name and the frame`() {
        val settings = LabSettings(bitratesKbps = listOf(1000), lengthTestSeconds = emptyList(), fps = 25, denoise = true, exactFrame = true)
        val variant = plan(30_000, settings, width = 1920, height = 1080).variants.single()
        assertEquals("L1_720p_1000k_25fps_dn_exact", variant.name)
        assertEquals(FrameSize(1280, 720), variant.frame)
        assertEquals(25, variant.fps)
        assertTrue(variant.denoise && variant.exactFrame)
    }

    @Test
    fun `a small source keeps its size in the name`() {
        assertEquals("L1_480p_800k", plan(30_000, width = 480, height = 854).variants.first().name)
    }
}
