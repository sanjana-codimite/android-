package com.crispstatus.app.ui.cloud

import com.crispstatus.app.cloud.CloudSettings
import com.crispstatus.app.cloud.PhoneNumbers
import java.text.DateFormat
import java.util.Date

enum class CloudField(val label: String, val hint: String) {
    PHONE_NUMBER_ID("Phone number ID", "From API Setup on developers.facebook.com"),
    TOKEN("Access token", "Permanent token of your system user (setup step 4)"),
    BUSINESS_NUMBER("Status number (Meta's test number)", "The number the videos come from, with + and country code"),
    OWNER_NUMBER("Your WhatsApp number", "The number the videos go to, with + and country code"),
}

/** Checked form values: numbers in international format, digits only. [token] null keeps the saved one. */
data class CloudFormValues(
    val phoneNumberId: String,
    val businessNumber: String,
    val ownerNumber: String,
    val token: String?,
)

/** Text fields of the Cloud settings screen. Pure: unit-tested. */
object CloudForm {
    private val WHITESPACE = Regex("\\s")

    /** The field texts for [settings]. The token field always starts empty: the saved token is never shown. */
    fun texts(settings: CloudSettings): Map<CloudField, String> = mapOf(
        CloudField.PHONE_NUMBER_ID to settings.phoneNumberId,
        CloudField.TOKEN to "",
        CloudField.BUSINESS_NUMBER to settings.businessNumber.withPlus(),
        CloudField.OWNER_NUMBER to settings.ownerNumber.withPlus(),
    )

    /** What's wrong with [text], or null when it's fine. */
    fun error(field: CloudField, text: String, hasSavedToken: Boolean): String? {
        val value = text.trim()
        return when (field) {
            CloudField.PHONE_NUMBER_ID -> when {
                value.isEmpty() -> "Required"
                !PhoneNumbers.isPhoneNumberId(value) -> "Digits only, as shown on Meta's API Setup page"
                else -> null
            }
            CloudField.TOKEN -> when {
                value.isEmpty() && !hasSavedToken -> "Required"
                WHITESPACE.containsMatchIn(value) -> "Paste the token without spaces or line breaks"
                else -> null
            }
            CloudField.BUSINESS_NUMBER, CloudField.OWNER_NUMBER -> when {
                value.isEmpty() -> "Required"
                PhoneNumbers.normalize(value) == null -> "Use international format: + then country code and number"
                else -> null
            }
        }
    }

    /** The checked values, or null when a field is wrong. */
    fun parse(texts: Map<CloudField, String>, hasSavedToken: Boolean): CloudFormValues? {
        fun text(field: CloudField) = texts[field].orEmpty().trim()
        if (CloudField.entries.any { error(it, text(it), hasSavedToken) != null }) return null
        return CloudFormValues(
            phoneNumberId = text(CloudField.PHONE_NUMBER_ID),
            businessNumber = PhoneNumbers.normalize(text(CloudField.BUSINESS_NUMBER)) ?: return null,
            ownerNumber = PhoneNumbers.normalize(text(CloudField.OWNER_NUMBER)) ?: return null,
            token = text(CloudField.TOKEN).ifEmpty { null },
        )
    }

    /** "Window open until 14:32 (estimate)", or how to open it. */
    fun windowText(settings: CloudSettings, now: Long): String {
        val until = settings.windowOpenUntil(now)
            ?: return "Window probably closed. Tap Activate and send the message to open it."
        return "Window open until ${DateFormat.getTimeInstance(DateFormat.SHORT).format(Date(until))} (estimate)"
    }

    private fun String.withPlus() = if (isEmpty()) "" else "+$this"
}
