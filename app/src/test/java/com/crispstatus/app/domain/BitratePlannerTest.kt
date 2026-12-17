package com.crispstatus.app.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class BitratePlannerTest {
    private val limits = Limits()
    private val sharp = Presets.SHARP.maxVideoBps

    // 16 MiB * 8 * 0.92
    private val budgetBits = 123_480_309.76

    @Test
    fun `10 s with audio is capped by the preset`() {
        val plan = BitratePlanner.plan(10_000, hasAudio = true, maxVideoBps = sharp, limits = limits)
        assertEquals(4_000_000, plan.videoBps)
        assertEquals(128_000, plan.audioBps)
        assertEquals(5_160_000L, plan.estimatedBytes)
        assertNull(plan.warning)
    }

    @Test
    fun `10 s without audio has no audio share`() {
        val plan = BitratePlanner.plan(10_000, hasAudio = false, maxVideoBps = sharp, limits = limits)
        assertEquals(4_000_000, plan.videoBps)
        assertEquals(0, plan.audioBps)
        assertEquals(5_000_000L, plan.estimatedBytes)
    }

    @Test
    fun `30 s with audio is capped by the size budget`() {
        val plan = BitratePlanner.plan(30_000, hasAudio = true, maxVideoBps = sharp, limits = limits)
        assertEquals((budgetBits / 30 - 128_000).toInt(), plan.videoBps)
        assertEquals(3_988_010, plan.videoBps)
        assertTrue(plan.estimatedBytes <= limits.sizeBudgetBytes * StatusSpec.SIZE_SAFETY_FACTOR)
        assertFalse(plan.tooLongForQuality)
    }

    @Test
    fun `30 s without audio gives the audio share to video`() {
        val plan = BitratePlanner.plan(30_000, hasAudio = false, maxVideoBps = sharp, limits = limits)
        assertEquals(4_000_000, plan.videoBps)
        assertEquals(15_000_000L, plan.estimatedBytes)
    }

    @Test
    fun `90 s with audio`() {
        val plan = BitratePlanner.plan(90_000, hasAudio = true, maxVideoBps = sharp, limits = limits)
        assertEquals(1_244_003, plan.videoBps)
        assertTrue(plan.estimatedBytes <= limits.sizeBudgetBytes * StatusSpec.SIZE_SAFETY_FACTOR)
        assertNull(plan.warning)
    }

    @Test
    fun `90 s without audio`() {
        val plan = BitratePlanner.plan(90_000, hasAudio = false, maxVideoBps = sharp, limits = limits)
        assertEquals(1_372_003, plan.videoBps)
    }

    @Test
    fun `long part warns to use split mode`() {
        val plan = BitratePlanner.plan(180_000, hasAudio = true, maxVideoBps = sharp, limits = limits)
        assertTrue(plan.tooLongForQuality)
        assertEquals(BitratePlanner.LONG_PART_WARNING, plan.warning)
    }

    @Test
    fun `fast loading preset caps lower`() {
        val plan = BitratePlanner.plan(10_000, hasAudio = true, maxVideoBps = Presets.FAST_LOADING.maxVideoBps, limits = limits)
        assertEquals(2_500_000, plan.videoBps)
    }

    @Test
    fun `settings overrides change the budget and audio bitrate`() {
        val custom = Limits.from(Overrides(sizeBudgetBytes = 8L * 1024 * 1024, audioBitrateBps = 96_000))
        val plan = BitratePlanner.plan(30_000, hasAudio = true, maxVideoBps = sharp, limits = custom)
        assertEquals((budgetBits / 2 / 30 - 96_000).toInt(), plan.videoBps)
        assertEquals(96_000, plan.audioBps)
    }

    @Test
    fun `bitrate never drops to zero`() {
        val tiny = Limits.from(Overrides(sizeBudgetBytes = 1024))
        val plan = BitratePlanner.plan(90_000, hasAudio = true, maxVideoBps = sharp, limits = tiny)
        assertTrue(plan.videoBps > 0)
        assertTrue(plan.tooLongForQuality)
    }
}
