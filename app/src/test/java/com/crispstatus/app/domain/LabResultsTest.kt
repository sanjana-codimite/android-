package com.crispstatus.app.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class LabResultsTest {
    private val sent = FileStats(
        name = "L3_720p_1500k.mp4", sizeBytes = 3_000_000, width = 720, height = 1280, fps = 30f,
        videoBitrateBps = 1_500_000, audioBitrateBps = 128_000, durationMs = 15_000, codec = "video/avc",
        profile = "Main, level 3.1", sha256 = "abc",
    )

    @Test
    fun `the same bytes are the same file`() {
        val copy = sent.copy(name = "VID-20261219-WA0001.mp4", sizeBytes = 3_000_100, videoBitrateBps = 1_200_000)
        assertEquals(CopyVerdict.SAME_FILE, CopyCompare.compare(sent, copy).verdict)
    }

    @Test
    fun `same size and bitrate without a hash is the same file`() {
        val copy = sent.copy(sha256 = null, videoBitrateBps = 1_505_000)
        assertEquals(CopyVerdict.SAME_FILE, CopyCompare.compare(sent, copy).verdict)
    }

    @Test
    fun `same video in a rewritten file is probably not re-encoded`() {
        val copy = sent.copy(sha256 = "def", sizeBytes = 2_990_000, videoBitrateBps = 1_480_000)
        assertEquals(CopyVerdict.NOT_REENCODED, CopyCompare.compare(sent, copy).verdict)
    }

    @Test
    fun `a lower bitrate or another size is a re-encode`() {
        val lower = CopyCompare.compare(sent, sent.copy(sha256 = "x", sizeBytes = 1_800_000, videoBitrateBps = 900_000))
        assertEquals(CopyComparison(CopyVerdict.REENCODED, -40), lower)
        assertEquals("Re-encoded by WhatsApp, video bitrate -40%", lower.describe())
        val smaller = sent.copy(sha256 = "x", width = 576, height = 1024, videoBitrateBps = 1_490_000)
        assertEquals(CopyVerdict.REENCODED, CopyCompare.compare(sent, smaller).verdict)
    }

    @Test
    fun `report lists every row`() {
        val row = LabRow(
            id = "1", name = "L3_720p_1500k", createdAtMillis = 0, videoKbps = 1500, fps = 30,
            denoise = false, exactFrame = false, fileName = "x.mp4", sent = sent,
        )
        val compared = row.copy(id = "2", name = "L4_720p_2000k", copy = sent.copy(sha256 = "x", sizeBytes = 1_800_000, videoBitrateBps = 900_000))
        val text = LabReport.text(listOf(row, compared), "Device: test")
        assertTrue(text.startsWith("Crisp Status quality lab results\nDevice: test\n"))
        assertTrue(text.contains("L3_720p_1500k (1500 kbps, 30 fps)\n  Sent:     720×1280, 30.0 fps, 1.50 Mbps, audio 128 kbps, 2.86 MB, 15.0 s, Main, level 3.1\n  WhatsApp: not compared yet"))
        assertTrue(text.contains("L4_720p_2000k (1500 kbps, 30 fps)"))
        assertTrue(text.contains("  Result:   Re-encoded by WhatsApp, video bitrate -40%"))
        assertTrue(LabReport.text(emptyList(), "Device: test").contains("No results yet."))
    }
}
