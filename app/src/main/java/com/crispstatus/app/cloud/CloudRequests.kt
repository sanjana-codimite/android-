package com.crispstatus.app.cloud

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.MediaType
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.MultipartBody
import okhttp3.Request
import okhttp3.RequestBody
import okhttp3.RequestBody.Companion.toRequestBody
import okio.BufferedSink
import okio.source
import java.io.File

/** Builds the Cloud API requests (CLAUDE.md 13.4). Pure: unit-tested without a network. */
object CloudRequests {
    const val GRAPH_HOST = "graph.facebook.com"

    // Meta Graph API version: v27.0 is the newest (released 4 Nov 2026, checked Dec 2026). Meta keeps
    // each version for about two years; see developers.facebook.com/docs/graph-api/changelog.
    const val GRAPH_VERSION = "v27.0"

    private val GRAPH_BASE: HttpUrl = "https://$GRAPH_HOST/".toHttpUrl()
    private val JSON_TYPE = "application/json; charset=utf-8".toMediaType()

    internal val json = Json {
        ignoreUnknownKeys = true
        explicitNulls = false
        encodeDefaults = true
    }

    /** GET /{phone-number-id}?fields=health_status,display_phone_number (CLAUDE.md 13.4.1). */
    fun health(config: CloudConfig): Request = Request.Builder()
        .url(
            GRAPH_BASE.newBuilder()
                .addPathSegment(GRAPH_VERSION)
                .addPathSegment(config.phoneNumberId)
                .addEncodedQueryParameter("fields", "health_status,display_phone_number")
                .build(),
        )
        .header("Authorization", "Bearer ${config.token}")
        .get()
        .build()

    /** POST /{phone-number-id}/media, multipart: messaging_product, type, file. */
    fun upload(config: CloudConfig, file: File, mimeType: String, onProgress: (Float) -> Unit): Request {
        val body = MultipartBody.Builder()
            .setType(MultipartBody.FORM)
            .addFormDataPart("messaging_product", "whatsapp")
            .addFormDataPart("type", mimeType)
            .addFormDataPart("file", file.name, ProgressFileBody(file, mimeType.toMediaType(), onProgress))
            .build()
        return post(config, "media", body)
    }

    /** POST /{phone-number-id}/messages: a video or image message with an uploaded media ID. */
    fun mediaMessage(config: CloudConfig, mediaId: String, mimeType: String): Request {
        val media = MediaRef(mediaId)
        val message = when (messageType(mimeType)) {
            TYPE_VIDEO -> OutgoingMessage(to = config.ownerNumber, type = TYPE_VIDEO, video = media)
            else -> OutgoingMessage(to = config.ownerNumber, type = TYPE_IMAGE, image = media)
        }
        return postJson(config, message)
    }

    /** POST /{phone-number-id}/messages: a text message. */
    fun textMessage(config: CloudConfig, text: String): Request =
        postJson(config, OutgoingMessage(to = config.ownerNumber, type = TYPE_TEXT, text = TextBody(text)))

    /** "video" or "image": the Cloud API message types for this app's outputs. */
    fun messageType(mimeType: String): String = when {
        mimeType.startsWith("video/") -> TYPE_VIDEO
        mimeType.startsWith("image/") -> TYPE_IMAGE
        else -> throw IllegalArgumentException("Can't send $mimeType through the Cloud API")
    }

    private fun postJson(config: CloudConfig, message: OutgoingMessage): Request =
        post(config, "messages", json.encodeToString(OutgoingMessage.serializer(), message).toRequestBody(JSON_TYPE))

    private fun post(config: CloudConfig, edge: String, body: RequestBody): Request = Request.Builder()
        .url(
            GRAPH_BASE.newBuilder()
                .addPathSegment(GRAPH_VERSION)
                .addPathSegment(config.phoneNumberId)
                .addPathSegment(edge)
                .build(),
        )
        .header("Authorization", "Bearer ${config.token}")
        .post(body)
        .build()

    private const val TYPE_VIDEO = "video"
    private const val TYPE_IMAGE = "image"
    private const val TYPE_TEXT = "text"
}

@Serializable
internal data class OutgoingMessage(
    @SerialName("messaging_product") val messagingProduct: String = "whatsapp",
    @SerialName("recipient_type") val recipientType: String = "individual",
    val to: String,
    val type: String,
    val video: MediaRef? = null,
    val image: MediaRef? = null,
    val text: TextBody? = null,
)

@Serializable
internal data class MediaRef(val id: String)

@Serializable
internal data class TextBody(val body: String)

/** A file request body that reports upload progress (0..1) as it is written to the network. */
private class ProgressFileBody(
    private val file: File,
    private val type: MediaType,
    private val onProgress: (Float) -> Unit,
) : RequestBody() {
    override fun contentType(): MediaType = type

    override fun contentLength(): Long = file.length()

    override fun writeTo(sink: BufferedSink) {
        val total = contentLength().coerceAtLeast(1)
        var written = 0L
        file.source().use { source ->
            while (true) {
                val read = source.read(sink.buffer, CHUNK_BYTES)
                if (read == -1L) break
                sink.flush()
                written += read
                onProgress(written.toFloat() / total)
            }
        }
    }

    private companion object {
        const val CHUNK_BYTES = 64L * 1024
    }
}
