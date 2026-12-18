package com.crispstatus.app.media

import java.io.InputStream

/** Small readers for checking an output file during calibration (shown in the Inspector). Pure Kotlin. */
object Mp4Inspect {
    private const val NAL_TYPE_SPS = 7
    private const val MAX_TOP_LEVEL_BOXES = 64

    /**
     * "Main, level 3.1" from an H.264 sequence parameter set (MediaExtractor's csd-0, which starts
     * with an Annex B start code). Null when [sps] isn't an SPS.
     */
    fun h264Profile(sps: ByteArray): String? {
        var start = 0
        while (start < sps.size && sps[start].toInt() == 0) start++
        if (start < 2 || start >= sps.size || sps[start].toInt() != 1) return null
        val header = start + 1
        if (header + 3 >= sps.size || (sps[header].toInt() and 0x1F) != NAL_TYPE_SPS) return null
        val profileIdc = sps[header + 1].toInt() and 0xFF
        val constraints = sps[header + 2].toInt() and 0xFF
        val levelIdc = sps[header + 3].toInt() and 0xFF
        val constrained = constraints and 0x40 != 0 // constraint_set1_flag
        val profile = when (profileIdc) {
            66 -> if (constrained) "Constrained Baseline" else "Baseline"
            77 -> "Main"
            88 -> "Extended"
            100 -> "High"
            110 -> "High 10"
            122 -> "High 4:2:2"
            244 -> "High 4:4:4"
            else -> "Profile $profileIdc"
        }
        val level = if (levelIdc % 10 == 0) "${levelIdc / 10}" else "${levelIdc / 10}.${levelIdc % 10}"
        return "$profile, level $level"
    }

    /**
     * True when the MP4 index (moov) comes before the media data (mdat), so playback can start
     * before the whole file is read ("fast start"). False when it comes after. Null when the
     * stream isn't an MP4 that this can read.
     */
    fun moovBeforeMdat(input: InputStream): Boolean? {
        val header = ByteArray(16)
        repeat(MAX_TOP_LEVEL_BOXES) {
            if (!input.readFully(header, 0, 8)) return null
            var size = header.uint32(0)
            var headerSize = 8L
            if (size == 1L) {
                if (!input.readFully(header, 8, 8)) return null
                size = (header.uint32(8) shl 32) or header.uint32(12)
                headerSize = 16L
            }
            when (String(header, 4, 4, Charsets.US_ASCII)) {
                "moov" -> return true
                "mdat" -> return false
            }
            // Size 0 means "to the end of the file": neither box can follow.
            if (size < headerSize || !input.skipFully(size - headerSize)) return null
        }
        return null
    }

    private fun ByteArray.uint32(offset: Int): Long =
        ((this[offset].toLong() and 0xFF) shl 24) or
            ((this[offset + 1].toLong() and 0xFF) shl 16) or
            ((this[offset + 2].toLong() and 0xFF) shl 8) or
            (this[offset + 3].toLong() and 0xFF)

    private fun InputStream.readFully(buffer: ByteArray, offset: Int, length: Int): Boolean {
        var read = 0
        while (read < length) {
            val count = read(buffer, offset + read, length - read)
            if (count < 0) return false
            read += count
        }
        return true
    }

    private fun InputStream.skipFully(count: Long): Boolean {
        var left = count
        while (left > 0) {
            val skipped = skip(left)
            if (skipped > 0) {
                left -= skipped
            } else if (read() < 0) {
                return false
            } else {
                left--
            }
        }
        return true
    }
}
