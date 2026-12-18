package com.crispstatus.app.domain

import kotlin.math.min

/** Values the owner can override in Settings. Null means "use the default from StatusSpec/Presets". */
data class Overrides(
    val maxStatusSeconds: Int? = null,
    val sizeBudgetBytes: Long? = null,
    val audioBitrateBps: Int? = null,
    val presetMaxVideoBps: Map<PresetId, Int> = emptyMap(),
    val customShortSidePx: Int? = null,
    val customMaxFps: Int? = null,
)

/** The limits in effect: [StatusSpec] defaults with the Settings [Overrides] applied. */
data class Limits(
    val maxStatusSeconds: Int = StatusSpec.MAX_STATUS_SECONDS,
    val sizeBudgetBytes: Long = StatusSpec.SIZE_BUDGET_BYTES,
    val audioBitrateBps: Int = StatusSpec.AUDIO_BITRATE_BPS,
    val presets: List<Preset> = Presets.defaults,
) {
    val maxStatusMs: Long get() = maxStatusSeconds * 1000L

    /** Split lengths offered in the UI, never longer than one status. */
    val splitOptionsSeconds: List<Int>
        get() = StatusSpec.SPLIT_OPTIONS_SECONDS.filter { it <= maxStatusSeconds }
            .ifEmpty { listOf(maxStatusSeconds) }

    fun preset(id: PresetId): Preset = presets.first { it.id == id }

    /** Cloud delivery is set up: no part may be bigger than the Cloud API accepts. */
    fun cappedForCloud(): Limits = copy(sizeBudgetBytes = min(sizeBudgetBytes, StatusSpec.CLOUD_MAX_BYTES))

    companion object {
        fun from(overrides: Overrides): Limits = Limits(
            maxStatusSeconds = overrides.maxStatusSeconds ?: StatusSpec.MAX_STATUS_SECONDS,
            sizeBudgetBytes = overrides.sizeBudgetBytes ?: StatusSpec.SIZE_BUDGET_BYTES,
            audioBitrateBps = overrides.audioBitrateBps ?: StatusSpec.AUDIO_BITRATE_BPS,
            presets = Presets.defaults.map { preset ->
                val withBitrate = overrides.presetMaxVideoBps[preset.id]
                    ?.let { preset.copy(maxVideoBps = it) } ?: preset
                if (preset.id == PresetId.CUSTOM) {
                    withBitrate.copy(
                        shortSidePx = overrides.customShortSidePx ?: preset.shortSidePx,
                        maxFps = overrides.customMaxFps ?: preset.maxFps,
                    )
                } else {
                    withBitrate
                }
            },
        )
    }
}
