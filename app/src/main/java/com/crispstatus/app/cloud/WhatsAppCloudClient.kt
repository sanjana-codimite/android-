package com.crispstatus.app.cloud

import kotlinx.coroutines.suspendCancellableCoroutine
import okhttp3.Call
import okhttp3.Callback
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import java.io.File
import java.io.IOException
import kotlin.coroutines.resumeWithException

/**
 * The only network code in the app (CLAUDE.md 13.4): uploads a file to Meta's WhatsApp Cloud API
 * and sends it to the owner's own number. Requests come from [CloudRequests]; answers are read by
 * [CloudResponses]. Errors are [CloudApiException]s (Meta answered) or IOExceptions (no answer).
 */
class WhatsAppCloudClient(private val http: OkHttpClient) {

    /** Meta's health check: can this number send messages right now, and if not, why. */
    suspend fun health(config: CloudConfig): CloudHealth = CloudHealth.parse(call(CloudRequests.health(config)))

    /** Uploads [file] and returns Meta's media ID. [onProgress] gets 0..1 while the file uploads. */
    suspend fun uploadMedia(config: CloudConfig, file: File, mimeType: String, onProgress: (Float) -> Unit): String =
        CloudResponses.mediaId(call(CloudRequests.upload(config, file, mimeType, onProgress)))

    /** Sends an uploaded file to the owner's number and returns the message ID (wamid). */
    suspend fun sendMedia(config: CloudConfig, mediaId: String, mimeType: String): String =
        CloudResponses.messageId(call(CloudRequests.mediaMessage(config, mediaId, mimeType)))

    /** Sends a text message to the owner's number (Test connection) and returns the message ID. */
    suspend fun sendText(config: CloudConfig, text: String): String =
        CloudResponses.messageId(call(CloudRequests.textMessage(config, text)))

    private suspend fun call(request: Request): String {
        val (status, body) = execute(request)
        if (status !in 200..299) throw CloudResponses.error(status, body)
        return body
    }

    /** Runs [request]; cancelling the coroutine cancels the call. */
    private suspend fun execute(request: Request): Pair<Int, String> = suspendCancellableCoroutine { continuation ->
        val call = http.newCall(request)
        continuation.invokeOnCancellation { call.cancel() }
        call.enqueue(
            object : Callback {
                override fun onFailure(call: Call, e: IOException) {
                    continuation.resumeWithException(e)
                }

                override fun onResponse(call: Call, response: Response) {
                    continuation.resumeWith(runCatching { response.use { it.code to it.body.string() } })
                }
            },
        )
    }
}
