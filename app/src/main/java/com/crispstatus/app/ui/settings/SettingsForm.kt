package com.crispstatus.app.ui.settings

import com.crispstatus.app.domain.Overrides
import com.crispstatus.app.domain.PresetId
import com.crispstatus.app.domain.Presets
import com.crispstatus.app.domain.StatusSpec
import java.util.Locale
import kotlin.math.roundToInt
import kotlin.math.roundToLong

/** One editable number on the Settings screen, in the unit the owner thinks in. */
enum class SettingField(val label: String, val unit: String, val min: Double, val max: Double, val decimals: Boolean) {
    MAX_SECONDS("Status length limit", "s", 5.0, 600.0, false),
    SIZE_BUDGET("Size budget per part", "MB", 1.0, 2000.0, true),
    AUDIO_BITRATE("Audio bitrate", "kbps", 32.0, 320.0, false),
    SHARP_BITRATE("Sharp: max video bitrate", "Mbps", 0.2, 50.0, true),
    FAST_BITRATE("Fast loading: max video bitrate", "Mbps", 0.2, 50.0, true),
    FULL_HD_BITRATE("Full HD (test): max video bitrate", "Mbps", 0.2, 50.0, true),
    CUSTOM_BITRATE("Custom: max video bitrate", "Mbps", 0.2, 50.0, true),
    CUSTOM_SHORT_SIDE("Custom: short side", "px", 144.0, 2160.0, false),
    CUSTOM_FPS("Custom: max frame rate", "fps", 1.0, 60.0, false),
}

/**
 * Converts between [Overrides] and the text in the Settings fields. An empty field means "use the
 * default". Pure Kotlin, unit-tested.
 */
object SettingsForm {
    private const val MB = 1024.0 * 1024.0

    private val presetOf = mapOf(
        SettingField.SHARP_BITRATE to PresetId.SHARP,
        SettingField.FAST_BITRATE to PresetId.FAST_LOADING,
        SettingField.FULL_HD_BITRATE to PresetId.FULL_HD,
        SettingField.CUSTOM_BITRATE to PresetId.CUSTOM,
    )

    /** The default for [field], in the field's unit. */
    fun defaultValue(field: SettingField): Double = when (field) {
        SettingField.MAX_SECONDS -> StatusSpec.MAX_STATUS_SECONDS.toDouble()
        SettingField.SIZE_BUDGET -> StatusSpec.SIZE_BUDGET_BYTES / MB
        SettingField.AUDIO_BITRATE -> StatusSpec.AUDIO_BITRATE_BPS / 1000.0
        SettingField.CUSTOM_SHORT_SIDE -> Presets.CUSTOM.shortSidePx.toDouble()
        SettingField.CUSTOM_FPS -> Presets.CUSTOM.maxFps.toDouble()
        else -> Presets.defaults.first { it.id == presetOf.getValue(field) }.maxVideoBps / 1_000_000.0
    }

    fun format(field: SettingField, value: Double): String =
        if (field.decimals) String.format(Locale.US, "%.1f", value).removeSuffix(".0") else value.roundToLong().toString()

    /** Field texts for the stored [overrides]; fields without an override are empty. */
    fun texts(overrides: Overrides): Map<SettingField, String> = SettingField.entries.associateWith { field ->
        val value: Double? = when (field) {
            SettingField.MAX_SECONDS -> overrides.maxStatusSeconds?.toDouble()
            SettingField.SIZE_BUDGET -> overrides.sizeBudgetBytes?.let { it / MB }
            SettingField.AUDIO_BITRATE -> overrides.audioBitrateBps?.let { it / 1000.0 }
            SettingField.CUSTOM_SHORT_SIDE -> overrides.customShortSidePx?.toDouble()
            SettingField.CUSTOM_FPS -> overrides.customMaxFps?.toDouble()
            else -> overrides.presetMaxVideoBps[presetOf.getValue(field)]?.let { it / 1_000_000.0 }
        }
        value?.let { format(field, it) }.orEmpty()
    }

    /** The error for [text], or null when it's empty (default) or a valid number. */
    fun error(field: SettingField, text: String): String? {
        if (text.isBlank()) return null
        val value = text.trim().toDoubleOrNull()
        val range = "${format(field, field.min)}–${format(field, field.max)} ${field.unit}"
        return when {
            value == null -> "Enter a number ($range)"
            value < field.min || value > field.max -> "Enter $range"
            !field.decimals && value % 1.0 != 0.0 -> "Enter a whole number"
            else -> null
        }
    }

    /** The overrides for [texts], or null when any field is invalid. */
    fun parse(texts: Map<SettingField, String>): Overrides? {
        if (SettingField.entries.any { error(it, texts[it].orEmpty()) != null }) return null
        fun value(field: SettingField): Double? = texts[field]?.trim()?.takeIf { it.isNotEmpty() }?.toDouble()
        return Overrides(
            maxStatusSeconds = value(SettingField.MAX_SECONDS)?.roundToInt(),
            sizeBudgetBytes = value(SettingField.SIZE_BUDGET)?.let { (it * MB).roundToLong() },
            audioBitrateBps = value(SettingField.AUDIO_BITRATE)?.let { (it * 1000).roundToInt() },
            presetMaxVideoBps = presetOf.mapNotNull { (field, id) ->
                value(field)?.let { id to (it * 1_000_000).roundToInt() }
            }.toMap(),
            // Video sizes must be even.
            customShortSidePx = value(SettingField.CUSTOM_SHORT_SIDE)?.let { it.roundToInt() / 2 * 2 },
            customMaxFps = value(SettingField.CUSTOM_FPS)?.roundToInt(),
        )
    }
}
