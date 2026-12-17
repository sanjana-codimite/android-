package com.crispstatus.app.domain

enum class PresetId { SHARP, FAST_LOADING, FULL_HD, CUSTOM }

/** A quality preset. [shortSidePx] and [maxFps] are upper limits: the app never upscales or raises fps. */
data class Preset(
    val id: PresetId,
    val label: String,
    val note: String,
    val shortSidePx: Int,
    val maxFps: Int,
    val maxVideoBps: Int,
)

object Presets {
    private val STATUS_FPS = StatusSpec.TARGET_FPS.toInt()

    // Android media guidance: 720×1280 H.264 suits roughly 1.5–5 Mbps.
    val SHARP = Preset(
        PresetId.SHARP, "Sharp", "The default.",
        shortSidePx = 720, maxFps = STATUS_FPS, maxVideoBps = 4_000_000,
    )
    val FAST_LOADING = Preset(
        PresetId.FAST_LOADING, "Fast loading", "Smaller files that load faster for viewers.",
        shortSidePx = 720, maxFps = STATUS_FPS, maxVideoBps = 2_500_000,
    )
    val FULL_HD = Preset(
        PresetId.FULL_HD, "Full HD (test)", "Experimental: WhatsApp may still downscale it.",
        shortSidePx = 1080, maxFps = STATUS_FPS, maxVideoBps = 6_000_000,
    )
    val CUSTOM = Preset(
        PresetId.CUSTOM, "Custom", "Your own values from Settings.",
        shortSidePx = 720, maxFps = STATUS_FPS, maxVideoBps = 4_000_000,
    )

    val defaults: List<Preset> = listOf(SHARP, FAST_LOADING, FULL_HD, CUSTOM)
}
