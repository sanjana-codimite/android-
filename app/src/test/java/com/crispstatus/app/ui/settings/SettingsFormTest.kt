package com.crispstatus.app.ui.settings

import com.crispstatus.app.domain.Limits
import com.crispstatus.app.domain.Overrides
import com.crispstatus.app.domain.PresetId
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class SettingsFormTest {
    @Test
    fun `empty fields mean defaults`() {
        val texts = SettingsForm.texts(Overrides())
        assertEquals(setOf(""), texts.values.toSet())
        assertEquals(Overrides(), SettingsForm.parse(texts))
    }

    @Test
    fun `overrides survive a round trip through the fields`() {
        val overrides = Overrides(
            maxStatusSeconds = 60,
            sizeBudgetBytes = 12L * 1024 * 1024,
            audioBitrateBps = 96_000,
            presetMaxVideoBps = mapOf(PresetId.SHARP to 3_500_000, PresetId.CUSTOM to 5_000_000),
            customShortSidePx = 1080,
            customMaxFps = 24,
        )
        val texts = SettingsForm.texts(overrides)
        assertEquals("12", texts[SettingField.SIZE_BUDGET])
        assertEquals("3.5", texts[SettingField.SHARP_BITRATE])
        assertEquals(overrides, SettingsForm.parse(texts))
    }

    @Test
    fun `parsed overrides change the limits`() {
        val texts = SettingsForm.texts(Overrides()).toMutableMap()
        texts[SettingField.MAX_SECONDS] = "60"
        texts[SettingField.FAST_BITRATE] = "2"
        val limits = Limits.from(requireNotNull(SettingsForm.parse(texts)))
        assertEquals(60, limits.maxStatusSeconds)
        assertEquals(2_000_000, limits.preset(PresetId.FAST_LOADING).maxVideoBps)
    }

    @Test
    fun `invalid values are rejected`() {
        assertNotNull(SettingsForm.error(SettingField.MAX_SECONDS, "abc"))
        assertNotNull(SettingsForm.error(SettingField.MAX_SECONDS, "1"))
        assertNotNull(SettingsForm.error(SettingField.MAX_SECONDS, "30.5"))
        assertNull(SettingsForm.error(SettingField.SIZE_BUDGET, "15.5"))
        assertNull(SettingsForm.error(SettingField.SIZE_BUDGET, " "))
        val texts = SettingsForm.texts(Overrides()) + (SettingField.AUDIO_BITRATE to "9999")
        assertNull(SettingsForm.parse(texts))
    }

    @Test
    fun `custom short side is made even`() {
        val texts = SettingsForm.texts(Overrides()) + (SettingField.CUSTOM_SHORT_SIDE to "721")
        assertEquals(720, SettingsForm.parse(texts)?.customShortSidePx)
    }

    @Test
    fun `defaults are shown in the field units`() {
        assertEquals("90", SettingsForm.format(SettingField.MAX_SECONDS, SettingsForm.defaultValue(SettingField.MAX_SECONDS)))
        assertEquals("16", SettingsForm.format(SettingField.SIZE_BUDGET, SettingsForm.defaultValue(SettingField.SIZE_BUDGET)))
        assertEquals("2.5", SettingsForm.format(SettingField.FAST_BITRATE, SettingsForm.defaultValue(SettingField.FAST_BITRATE)))
    }
}
