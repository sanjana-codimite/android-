package com.crispstatus.app.domain

/**
 * How the Video screen starts, including the pre-processing options of CLAUDE.md Phase 8. All off
 * by default; "Use these settings" in the Quality lab sets them to the winning lab variant.
 */
data class VideoDefaults(
    val presetId: PresetId = PresetId.SHARP,
    val frameMode: FrameMode = FrameMode.KEEP_SHAPE,
    /** Light edge-preserving denoise before encoding. */
    val denoise: Boolean = false,
    /** Start in "Split into parts → 30 s" instead of Full length. */
    val split30: Boolean = false,
)
