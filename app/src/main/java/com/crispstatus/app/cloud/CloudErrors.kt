package com.crispstatus.app.cloud

import com.crispstatus.app.domain.StatusSpec
import java.io.IOException
import java.net.SocketTimeoutException

/** What the error screen offers next to "Copy details". */
enum class CloudAction { OPEN_CHAT, CLOUD_SETTINGS, NONE }

/** A Cloud error in plain words, with the button that helps (CLAUDE.md 13.4). */
data class CloudProblem(val message: String, val action: CloudAction)

/** A file is bigger than the Cloud API accepts. */
class CloudLimitException(message: String) : Exception(message)

/** Turns Cloud errors into plain messages. Pure: unit-tested. */
object CloudErrors {
    // Graph API error codes (Meta's WhatsApp Cloud API error code reference).
    private const val CODE_OUTSIDE_WINDOW = 131047
    private const val CODE_TOKEN_INVALID = 190
    private const val CODE_NOT_ALLOWED_RECIPIENT = 131030
    private const val CODE_ACCOUNT_LOCKED = 131031
    private const val CODE_NOT_REGISTERED = 133010
    private const val CODE_NO_PERMISSION = 10
    private const val CODE_NO_PERMISSION_200 = 200
    private const val CODE_INVALID_PARAMETER = 100
    private const val SUBCODE_UNKNOWN_OBJECT = 33
    private const val HTTP_UNAUTHORIZED = 401

    fun describe(error: Throwable): CloudProblem = when (error) {
        is CloudApiException -> fromMeta(error)
        is CloudBlockedException -> CloudProblem(error.message.orEmpty(), CloudAction.NONE)
        is CloudSetupException -> CloudProblem(error.message.orEmpty(), CloudAction.CLOUD_SETTINGS)
        is CloudLimitException -> CloudProblem(error.message.orEmpty(), CloudAction.NONE)
        is SocketTimeoutException -> CloudProblem(
            "Meta's server didn't answer in time. Check your internet connection and try again.",
            CloudAction.NONE,
        )
        is IOException -> CloudProblem(
            "Can't reach Meta's server. Check your internet connection and try again.",
            CloudAction.NONE,
        )
        else -> CloudProblem(
            "Something went wrong: ${error.javaClass.simpleName}. ${error.message.orEmpty()}".trim(),
            CloudAction.NONE,
        )
    }

    private fun fromMeta(e: CloudApiException): CloudProblem = when {
        e.code == CODE_OUTSIDE_WINDOW -> CloudProblem(
            "The ${StatusSpec.CLOUD_WINDOW_HOURS}-hour window is closed. Open your Status number chat and " +
                "send any message, then try again.",
            CloudAction.OPEN_CHAT,
        )
        e.code == CODE_TOKEN_INVALID || e.httpStatus == HTTP_UNAUTHORIZED -> CloudProblem(
            "Meta didn't accept the access token: it's wrong or has expired. Enter a new token in Cloud settings.",
            CloudAction.CLOUD_SETTINGS,
        )
        e.code == CODE_NOT_ALLOWED_RECIPIENT -> CloudProblem(
            "Your number isn't on the test number's list of allowed recipients. On Meta's API Setup page, " +
                "add your own WhatsApp number as a recipient (setup step 3), then try again.",
            CloudAction.CLOUD_SETTINGS,
        )
        e.code == CODE_ACCOUNT_LOCKED -> CloudProblem(
            "Meta has locked your WhatsApp Business account. Check WhatsApp Manager → Account overview " +
                "and request a review. Normal sharing still works.",
            CloudAction.NONE,
        )
        e.code == CODE_NOT_REGISTERED -> CloudProblem(
            "Your Status number isn't active on the Cloud API yet. Follow docs/cloud-setup.md in the repo " +
                "(the same steps are in Cloud settings).",
            CloudAction.CLOUD_SETTINGS,
        )
        e.code == CODE_NO_PERMISSION || e.code == CODE_NO_PERMISSION_200 -> CloudProblem(
            "The access token isn't allowed to send messages. Create a token with " +
                "whatsapp_business_messaging (setup step 4) and enter it in Cloud settings.",
            CloudAction.CLOUD_SETTINGS,
        )
        e.code == CODE_INVALID_PARAMETER && e.subcode == SUBCODE_UNKNOWN_OBJECT -> CloudProblem(
            "Meta can't find that Phone number ID. Check it in Cloud settings.",
            CloudAction.CLOUD_SETTINGS,
        )
        // Media and format errors: Meta's own words.
        else -> CloudProblem(
            "Meta says: ${e.metaMessage}" + (e.details?.let { " ($it)" } ?: ""),
            CloudAction.NONE,
        )
    }
}
