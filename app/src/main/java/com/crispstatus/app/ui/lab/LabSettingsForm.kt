package com.crispstatus.app.ui.lab

import com.crispstatus.app.domain.LabSettings
import com.crispstatus.app.domain.StatusSpec

enum class LabField(val label: String, val hint: String) {
    BITRATES("Video bitrates (kbps)", "Comma-separated, for example 800, 1000, 1500"),
    CLIP_SECONDS("Length of the bitrate tests (s)", "Each bitrate is exported this long, from the start of the clip"),
    LENGTH_KBPS("Bitrate of the length tests (kbps)", "Exported again at the lengths below"),
    LENGTH_SECONDS("Length tests (s)", "Comma-separated, for example 30, 60. Empty for none"),
}

/** The text fields of the lab settings screen. Pure Kotlin, unit-tested. */
object LabSettingsForm {
    private const val MIN_KBPS = 100
    private const val MAX_KBPS = 20_000
    private const val MAX_BITRATES = 10
    private const val MAX_LENGTH_TESTS = 4
    private const val MIN_SECONDS = 3

    fun texts(settings: LabSettings): Map<LabField, String> = mapOf(
        LabField.BITRATES to settings.bitratesKbps.joinToString(", "),
        LabField.CLIP_SECONDS to settings.clipSeconds.toString(),
        LabField.LENGTH_KBPS to settings.lengthTestKbps.toString(),
        LabField.LENGTH_SECONDS to settings.lengthTestSeconds.joinToString(", "),
    )

    fun error(field: LabField, text: String): String? {
        val maxSeconds = StatusSpec.MAX_STATUS_SECONDS
        return when (field) {
            LabField.BITRATES -> listError(text, MIN_KBPS, MAX_KBPS, "kbps", required = true, maxCount = MAX_BITRATES)
            LabField.CLIP_SECONDS -> numberError(text, MIN_SECONDS, maxSeconds, "s")
            LabField.LENGTH_KBPS -> numberError(text, MIN_KBPS, MAX_KBPS, "kbps")
            LabField.LENGTH_SECONDS -> listError(text, MIN_SECONDS, maxSeconds, "s", required = false, maxCount = MAX_LENGTH_TESTS)
        }
    }

    /** The settings, or null when a field is wrong. The switches and frame rate come from [base]. */
    fun parse(texts: Map<LabField, String>, base: LabSettings): LabSettings? {
        if (LabField.entries.any { error(it, texts[it].orEmpty()) != null }) return null
        return base.copy(
            bitratesKbps = ints(texts[LabField.BITRATES].orEmpty()),
            clipSeconds = texts[LabField.CLIP_SECONDS].orEmpty().trim().toInt(),
            lengthTestKbps = texts[LabField.LENGTH_KBPS].orEmpty().trim().toInt(),
            lengthTestSeconds = ints(texts[LabField.LENGTH_SECONDS].orEmpty()),
        )
    }

    private fun numberError(text: String, min: Int, max: Int, unit: String): String? {
        val value = text.trim().toIntOrNull()
        return if (value == null || value < min || value > max) "Enter a whole number, $min–$max $unit" else null
    }

    private fun listError(text: String, min: Int, max: Int, unit: String, required: Boolean, maxCount: Int): String? {
        val parts = text.split(",").map { it.trim() }.filter { it.isNotEmpty() }
        return when {
            parts.isEmpty() -> if (required) "Enter at least one value" else null
            parts.size > maxCount -> "At most $maxCount values"
            parts.any { it.toIntOrNull()?.let { v -> v in min..max } != true } -> "Whole numbers, $min–$max $unit, separated by commas"
            else -> null
        }
    }

    private fun ints(text: String) = text.split(",").mapNotNull { it.trim().toIntOrNull() }
}
