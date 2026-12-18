package com.crispstatus.app.media

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.io.ByteArrayOutputStream

class Mp4InspectTest {
    private fun bytes(vararg values: Int) = ByteArray(values.size) { values[it].toByte() }

    @Test
    fun `reads profile and level from an SPS`() {
        assertEquals("Main, level 3.1", Mp4Inspect.h264Profile(bytes(0, 0, 0, 1, 0x67, 0x4D, 0x40, 0x1F, 0x95)))
        assertEquals("High, level 4", Mp4Inspect.h264Profile(bytes(0, 0, 1, 0x67, 0x64, 0x00, 0x28, 0xAC)))
        assertEquals("Constrained Baseline, level 3", Mp4Inspect.h264Profile(bytes(0, 0, 0, 1, 0x67, 0x42, 0xC0, 0x1E, 0x00)))
    }

    @Test
    fun `anything other than an SPS gives no profile`() {
        assertNull(Mp4Inspect.h264Profile(bytes(0, 0, 0, 1, 0x68, 0xEE, 0x3C, 0x80, 0x00))) // PPS
        assertNull(Mp4Inspect.h264Profile(bytes(0x67, 0x4D, 0x40, 0x1F))) // no start code
        assertNull(Mp4Inspect.h264Profile(bytes(0, 0, 0, 1, 0x67))) // cut short
    }

    private fun box(type: String, payload: Int = 8): ByteArray {
        val size = 8 + payload
        return bytes(size ushr 24, size ushr 16 and 0xFF, size ushr 8 and 0xFF, size and 0xFF) +
            type.toByteArray(Charsets.US_ASCII) + ByteArray(payload)
    }

    private fun largeBox(type: String, payload: Int = 8): ByteArray {
        val size = 16 + payload
        return bytes(0, 0, 0, 1) + type.toByteArray(Charsets.US_ASCII) +
            bytes(0, 0, 0, 0, size ushr 24, size ushr 16 and 0xFF, size ushr 8 and 0xFF, size and 0xFF) + ByteArray(payload)
    }

    private fun stream(vararg boxes: ByteArray) = ByteArrayOutputStream().apply { boxes.forEach { write(it) } }.toByteArray().inputStream()

    @Test
    fun `moov before mdat is fast start`() {
        assertEquals(true, Mp4Inspect.moovBeforeMdat(stream(box("ftyp", 16), box("moov", 400), box("free"), box("mdat", 1000))))
    }

    @Test
    fun `mdat before moov is not fast start`() {
        assertEquals(false, Mp4Inspect.moovBeforeMdat(stream(box("ftyp", 16), box("free"), box("mdat", 1000), box("moov", 400))))
    }

    @Test
    fun `64-bit box sizes are skipped correctly`() {
        assertEquals(true, Mp4Inspect.moovBeforeMdat(stream(box("ftyp", 16), largeBox("free", 32), box("moov"))))
    }

    @Test
    fun `not an MP4 gives no answer`() {
        assertNull(Mp4Inspect.moovBeforeMdat("hello world, this is not an mp4".toByteArray().inputStream()))
        assertNull(Mp4Inspect.moovBeforeMdat(ByteArray(0).inputStream()))
    }
}
