package com.crispstatus.app.cloud

import com.crispstatus.app.domain.StatusSpec
import java.util.concurrent.TimeUnit

/** What Cloud settings hold, without the token (it stays encrypted until a request needs it). */
data class CloudSettings(
    val phoneNumberId: String = "",
    /** Meta's test business number: the videos arrive from it. International format, digits only. */
    val businessNumber: String = "",
    /** The owner's own WhatsApp number: the videos are sent to it. International format, digits only. */
    val ownerNumber: String = "",
    val hasToken: Boolean = false,
    /** Test connection worked with exactly these settings. */
    val verified: Boolean = false,
    /** When the owner last tapped Activate: an estimate of when the 24-hour window opened. */
    val activatedAtMillis: Long? = null,
) {
    val isComplete: Boolean
        get() = phoneNumberId.isNotEmpty() && businessNumber.isNotEmpty() && ownerNumber.isNotEmpty() && hasToken

    /** Cloud delivery only shows in the app once Test connection has worked (CLAUDE.md 13). */
    val ready: Boolean get() = isComplete && verified

    /** When the 24-hour window probably closes, or null if it is probably closed at [now]. */
    fun windowOpenUntil(now: Long): Long? = activatedAtMillis
        ?.plus(TimeUnit.HOURS.toMillis(StatusSpec.CLOUD_WINDOW_HOURS.toLong()))
        ?.takeIf { it > now }
}

/** Everything a Cloud API call needs, token included. Its toString() hides the token. */
class CloudConfig(
    val phoneNumberId: String,
    val token: String,
    val businessNumber: String,
    val ownerNumber: String,
) {
    override fun toString() = "CloudConfig(phoneNumberId=$phoneNumberId, token=hidden)"
}

/** Cloud settings are missing, incomplete or can't be read. */
class CloudSetupException(message: String, cause: Throwable? = null) : Exception(message, cause)

object PhoneNumbers {
    private val SEPARATORS = Regex("[\\s()\\-.]")

    /**
     * "+94 77 123 4567" or "0094771234567" → "94771234567": international format, digits only, as
     * the Cloud API and wa.me links want it. Null when [input] isn't a number in that format.
     */
    fun normalize(input: String): String? {
        val compact = input.trim().replace(SEPARATORS, "")
        val digits = when {
            compact.startsWith("+") -> compact.drop(1)
            compact.startsWith("00") -> compact.drop(2)
            else -> compact
        }
        return digits.takeIf { it.length in 8..15 && it.all { c -> c in '0'..'9' } && !it.startsWith("0") }
    }

    /** "•••4567": enough to recognise a number in logs without writing it down. */
    fun mask(number: String): String = "•••" + number.takeLast(4)

    /** Meta's Phone number ID: a long number from the API Setup page. */
    fun isPhoneNumberId(input: String): Boolean = input.length in 5..30 && input.all { it in '0'..'9' }
}

object CloudLinks {
    /** The chat with the Status number, with "Start" typed in: sending it opens the 24-hour window. */
    fun activate(businessNumber: String): String = "https://wa.me/$businessNumber?text=Start"

    /** The chat with the Status number, where the sent videos arrive. */
    fun chat(businessNumber: String): String = "https://wa.me/$businessNumber"
}
