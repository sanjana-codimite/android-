package com.crispstatus.app.cloud

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonPrimitive

/**
 * An error answer from the Graph API, or an answer the app couldn't read. Holds only what Meta
 * sent back (never the token), so it is safe to copy into a report.
 */
class CloudApiException(
    val httpStatus: Int,
    val code: Int?,
    val subcode: Int?,
    val metaMessage: String,
    val details: String?,
    val traceId: String?,
) : Exception(
    buildString {
        append("Graph API error")
        code?.let { append(" $it") }
        subcode?.let { append("/$it") }
        append(" (HTTP $httpStatus): $metaMessage")
        details?.let { append(" | $it") }
        traceId?.let { append(" | fbtrace_id $it") }
    },
)

/** Reads Cloud API answers. Pure: unit-tested without a network. */
object CloudResponses {
    private const val MAX_RAW_CHARS = 300

    fun mediaId(body: String): String = decode(body, MediaUploadAnswer.serializer()).id

    fun messageId(body: String): String = decode(body, SendAnswer.serializer()).messages.firstOrNull()?.id
        ?: throw unreadable(200, body)

    fun error(httpStatus: Int, body: String): CloudApiException {
        val error = try {
            CloudRequests.json.decodeFromString(ErrorAnswer.serializer(), body).error
        } catch (_: SerializationException) {
            null
        } catch (_: IllegalArgumentException) {
            null
        } ?: return CloudApiException(httpStatus, null, null, "HTTP $httpStatus", body.take(MAX_RAW_CHARS).ifBlank { null }, null)
        return CloudApiException(
            httpStatus = httpStatus,
            code = error.code,
            subcode = error.subcode,
            metaMessage = error.message ?: "HTTP $httpStatus",
            details = error.data.details() ?: error.userMessage,
            traceId = error.traceId,
        )
    }

    internal fun <T> decode(body: String, serializer: kotlinx.serialization.KSerializer<T>): T = try {
        CloudRequests.json.decodeFromString(serializer, body)
    } catch (_: SerializationException) {
        throw unreadable(200, body)
    } catch (_: IllegalArgumentException) {
        throw unreadable(200, body)
    }

    private fun unreadable(httpStatus: Int, body: String) =
        CloudApiException(httpStatus, null, null, "Meta's answer couldn't be read", body.take(MAX_RAW_CHARS), null)

    /** error_data is an object with "details" in WhatsApp errors, a plain string in some others. */
    private fun JsonElement?.details(): String? = when (this) {
        is JsonObject -> this["details"]?.jsonPrimitive?.contentOrNull
        is JsonPrimitive -> contentOrNull
        else -> null
    }
}

@Serializable
private data class MediaUploadAnswer(val id: String)

@Serializable
private data class SendAnswer(val messages: List<SentMessage> = emptyList())

@Serializable
private data class SentMessage(val id: String)

@Serializable
private data class ErrorAnswer(val error: GraphError? = null)

@Serializable
private data class GraphError(
    val message: String? = null,
    val code: Int? = null,
    @SerialName("error_subcode") val subcode: Int? = null,
    @SerialName("error_user_msg") val userMessage: String? = null,
    @SerialName("error_data") val data: JsonElement? = null,
    @SerialName("fbtrace_id") val traceId: String? = null,
)
