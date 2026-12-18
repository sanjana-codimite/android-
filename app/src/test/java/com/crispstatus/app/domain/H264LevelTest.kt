package com.crispstatus.app.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class H264LevelTest {
    @Test
    fun `720p at 30 fps is level 3_1 in both orientations`() {
        assertEquals(H264Level.L3_1, H264Level.lowestFor(720, 1280, 30f, 4_000_000))
        assertEquals(H264Level.L3_1, H264Level.lowestFor(1280, 720, 30f, 4_000_000))
        assertEquals(H264Level.L3_1, H264Level.lowestFor(480, 854, 29.97f, 2_500_000))
    }

    @Test
    fun `1080p at 30 fps is level 4`() {
        assertEquals(H264Level.L4, H264Level.lowestFor(1080, 1920, 30f, 6_000_000))
    }

    @Test
    fun `a higher frame rate or bitrate needs a higher level`() {
        assertEquals(H264Level.L3_2, H264Level.lowestFor(720, 1280, 60f, 4_000_000))
        assertEquals(H264Level.L3_2, H264Level.lowestFor(720, 1280, 30f, 15_000_000))
        assertEquals(H264Level.L4_1, H264Level.lowestFor(1080, 1920, 30f, 25_000_000))
    }

    @Test
    fun `4K is level 5_1 and 8K fits no level`() {
        assertEquals(H264Level.L5_1, H264Level.lowestFor(2160, 3840, 30f, 20_000_000))
        assertNull(H264Level.lowestFor(4320, 7680, 30f, 20_000_000))
    }

    @Test
    fun `a very long side needs a level that allows it`() {
        // 1×250 macroblocks: few in total, but longer than level 3.1 or 3.2 allow on one side.
        assertEquals(H264Level.L4, H264Level.lowestFor(16, 4000, 30f, 1_000_000))
    }
}
