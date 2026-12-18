package com.crispstatus.app.domain

import kotlinx.serialization.Serializable
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

/** What the Inspector reads from one file, kept in the lab results. Sizes are as displayed. */
@Serializable
data class FileStats(
    val name: String,
    val sizeBytes: Long,
    val width: Int,
    val height: Int,
    val fps: Float? = null,
    val videoBitrateBps: Int? = null,
    val audioBitrateBps: Int? = null,
    val durationMs: Long? = null,
    val codec: String? = null,
    val profile: String? = null,
    val sha256: String? = null,
)

/** One exported lab variant and, once compared, WhatsApp's copy of it. */
@Serializable
data class LabRow(
    val id: String,
    val name: String,
    val createdAtMillis: Long,
    val videoKbps: Int,
    val fps: Int,
    val denoise: Boolean,
    val exactFrame: Boolean,
    /** The exported file in the app's output folder; deleted after 24 h like other outputs. */
    val fileName: String,
    val sent: FileStats,
    val copy: FileStats? = null,
)

enum class CopyVerdict {
    /** Byte for byte the same file, or the same frame, file size and video bitrate. */
    SAME_FILE,

    /** Same frame size and video bitrate, but the file was rewritten. */
    NOT_REENCODED,

    REENCODED,
}

data class CopyComparison(val verdict: CopyVerdict, val bitrateChangePercent: Int?) {
    fun describe(): String = when (verdict) {
        CopyVerdict.SAME_FILE -> "Same file: WhatsApp didn't re-encode it"
        CopyVerdict.NOT_REENCODED -> "Same video, file rewritten: probably not re-encoded"
        CopyVerdict.REENCODED -> "Re-encoded by WhatsApp" +
            (bitrateChangePercent?.let { ", video bitrate ${if (it > 0) "+" else ""}$it%" } ?: "")
    }
}

/** Compares a sent file with WhatsApp's copy of it (CLAUDE.md Phase 8). Pure Kotlin, unit-tested. */
object CopyCompare {
    // Bitrates are measured from the samples, so a rewritten container can shift them a little.
    private const val SAME_BITRATE_TOLERANCE = 0.01
    private const val REWRITTEN_BITRATE_TOLERANCE = 0.02

    fun compare(sent: FileStats, copy: FileStats): CopyComparison {
        val ratio = ratio(copy.videoBitrateBps, sent.videoBitrateBps)
        val change = ratio?.let { ((it - 1) * 100).roundToInt() }
        val sameHash = sent.sha256 != null && sent.sha256 == copy.sha256
        val sameFrame = sent.width == copy.width && sent.height == copy.height
        val sameBitrate = ratio == null || abs(ratio - 1) <= SAME_BITRATE_TOLERANCE
        val verdict = when {
            sameHash || (sameFrame && sent.sizeBytes == copy.sizeBytes && sameBitrate) -> CopyVerdict.SAME_FILE
            sameFrame && ratio != null && abs(ratio - 1) <= REWRITTEN_BITRATE_TOLERANCE -> CopyVerdict.NOT_REENCODED
            else -> CopyVerdict.REENCODED
        }
        return CopyComparison(verdict, change)
    }

    private fun ratio(copy: Int?, sent: Int?): Double? =
        if (copy != null && sent != null && sent > 0) copy.toDouble() / sent else null
}

/** The lab results as plain text, to paste to Claude. Pure Kotlin, unit-tested. */
object LabReport {
    fun text(rows: List<LabRow>, header: String): String = buildString {
        appendLine("Crisp Status quality lab results")
        appendLine(header)
        if (rows.isEmpty()) appendLine("\nNo results yet.")
        rows.forEach { row ->
            appendLine()
            val options = listOfNotNull(
                "${row.fps} fps",
                if (row.denoise) "denoise" else null,
                if (row.exactFrame) "exact frame" else null,
            )
            appendLine("${row.name} (${row.videoKbps} kbps, ${options.joinToString(", ")})")
            appendLine("  Sent:     ${stats(row.sent)}")
            val copy = row.copy
            if (copy == null) {
                appendLine("  WhatsApp: not compared yet")
            } else {
                appendLine("  WhatsApp: ${stats(copy)}")
                appendLine("  Result:   ${CopyCompare.compare(row.sent, copy).describe()}")
            }
        }
    }

    fun stats(stats: FileStats): String = listOfNotNull(
        "${stats.width}×${stats.height}",
        stats.fps?.let { String.format(Locale.US, "%.1f fps", it) },
        stats.videoBitrateBps?.let { String.format(Locale.US, "%.2f Mbps", it / 1_000_000.0) },
        stats.audioBitrateBps?.let { "audio ${it / 1000} kbps" },
        String.format(Locale.US, "%.2f MB", stats.sizeBytes / (1024.0 * 1024.0)),
        stats.durationMs?.let { String.format(Locale.US, "%.1f s", it / 1000.0) },
        stats.profile ?: stats.codec,
    ).joinToString(", ")
}
