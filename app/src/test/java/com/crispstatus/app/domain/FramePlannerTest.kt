package com.crispstatus.app.domain

import com.crispstatus.app.domain.FrameMode.FIT_9_16
import com.crispstatus.app.domain.FrameMode.KEEP_SHAPE
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class FramePlannerTest {
    private fun keep(w: Int, h: Int, short: Int = 720) = FramePlanner.plan(w, h, short, KEEP_SHAPE)
    private fun fit(w: Int, h: Int, short: Int = 720) = FramePlanner.plan(w, h, short, FIT_9_16)

    @Test
    fun `1080p is scaled to 720p keeping the shape`() {
        assertEquals(FrameSize(1280, 720), keep(1920, 1080))
        assertEquals(FrameSize(720, 1280), keep(1080, 1920))
        assertEquals(FrameSize(1280, 720), keep(3840, 2160))
        assertEquals(FrameSize(960, 720), keep(1440, 1080))
    }

    @Test
    fun `small sources are never upscaled`() {
        assertEquals(FrameSize(640, 360), keep(640, 360))
        assertEquals(FrameSize(1280, 720), keep(1280, 720, short = 1080))
    }

    @Test
    fun `sizes are always even`() {
        assertEquals(FrameSize(1000, 562), keep(1001, 563))
        val odd = keep(2001, 1125)
        assertEquals(0, odd.width % 2)
        assertEquals(0, odd.height % 2)
    }

    @Test
    fun `full HD preset keeps 1080p`() {
        assertEquals(FrameSize(1920, 1080), keep(1920, 1080, short = 1080))
        assertEquals(FrameSize(1080, 1920), keep(2160, 3840, short = 1080))
    }

    @Test
    fun `fit 9 by 16 gives a portrait frame`() {
        assertEquals(FrameSize(720, 1280), fit(1920, 1080))
        assertEquals(FrameSize(720, 1280), fit(1080, 1920))
        assertEquals(FrameSize(1080, 1920), fit(1920, 1080, short = 1080))
    }

    @Test
    fun `fit 9 by 16 never upscales small sources`() {
        assertEquals(FrameSize(360, 640), fit(640, 360))
    }

    @Test
    fun `frames are dropped only above the preset fps`() {
        assertTrue(FramePlanner.needsFrameDrop(60f, 30))
        assertTrue(FramePlanner.needsFrameDrop(30.6f, 30))
        assertFalse(FramePlanner.needsFrameDrop(30.02f, 30))
        assertFalse(FramePlanner.needsFrameDrop(24f, 30))
        assertFalse(FramePlanner.needsFrameDrop(null, 30))
    }

    @Test
    fun `exact 16 by 9 keeps the source's orientation`() {
        assertEquals(FrameSize(720, 1280), FramePlanner.plan(1080, 1920, 720, FrameMode.EXACT_16_9))
        assertEquals(FrameSize(1280, 720), FramePlanner.plan(1920, 1080, 720, FrameMode.EXACT_16_9))
        // Other shapes get the same exact frame (letterboxed).
        assertEquals(FrameSize(720, 1280), FramePlanner.plan(1080, 1440, 720, FrameMode.EXACT_16_9))
        assertEquals(FrameSize(720, 1280), FramePlanner.plan(1080, 2340, 720, FrameMode.EXACT_16_9))
    }

    @Test
    fun `exact 16 by 9 never upscales`() {
        assertEquals(FrameSize(480, 852), FramePlanner.plan(480, 854, 720, FrameMode.EXACT_16_9))
    }
}
