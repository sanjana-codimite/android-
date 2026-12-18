package com.crispstatus.app.domain

import org.junit.Assert.assertEquals
import org.junit.Test

class LimitsTest {
    @Test
    fun `defaults come from StatusSpec and Presets`() {
        val limits = Limits.from(Overrides())
        assertEquals(StatusSpec.MAX_STATUS_SECONDS, limits.maxStatusSeconds)
        assertEquals(StatusSpec.SIZE_BUDGET_BYTES, limits.sizeBudgetBytes)
        assertEquals(StatusSpec.AUDIO_BITRATE_BPS, limits.audioBitrateBps)
        assertEquals(Presets.defaults, limits.presets)
        assertEquals(listOf(30, 60, 90), limits.splitOptionsSeconds)
    }

    @Test
    fun `preset bitrate and custom preset overrides apply`() {
        val limits = Limits.from(
            Overrides(
                presetMaxVideoBps = mapOf(PresetId.SHARP to 3_000_000, PresetId.CUSTOM to 5_000_000),
                customShortSidePx = 1080,
                customMaxFps = 24,
            ),
        )
        assertEquals(3_000_000, limits.preset(PresetId.SHARP).maxVideoBps)
        assertEquals(Presets.FAST_LOADING, limits.preset(PresetId.FAST_LOADING))
        val custom = limits.preset(PresetId.CUSTOM)
        assertEquals(5_000_000, custom.maxVideoBps)
        assertEquals(1080, custom.shortSidePx)
        assertEquals(24, custom.maxFps)
    }

    @Test
    fun `split options never exceed the status length`() {
        assertEquals(listOf(30, 60), Limits.from(Overrides(maxStatusSeconds = 60)).splitOptionsSeconds)
        assertEquals(listOf(20), Limits.from(Overrides(maxStatusSeconds = 20)).splitOptionsSeconds)
    }

    @Test
    fun `Cloud delivery caps the size budget at the Cloud API limit`() {
        assertEquals(StatusSpec.CLOUD_MAX_BYTES, Limits().cappedForCloud().sizeBudgetBytes)
        assertEquals(StatusSpec.CLOUD_MAX_BYTES, Limits.from(Overrides(sizeBudgetBytes = 30_000_000)).cappedForCloud().sizeBudgetBytes)
        assertEquals(10_000_000L, Limits.from(Overrides(sizeBudgetBytes = 10_000_000)).cappedForCloud().sizeBudgetBytes)
    }
}
