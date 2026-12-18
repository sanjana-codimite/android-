package com.crispstatus.app.cloud

import android.content.Context
import com.crispstatus.app.data.OutputItem
import com.crispstatus.app.diag.AppLog
import com.crispstatus.app.diag.CrashReporter
import com.crispstatus.app.domain.StatusSpec
import com.crispstatus.app.ui.common.formatMegabytes
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.io.File

/** Where "Send via Cloud" is. [files] says which result it belongs to. */
sealed interface CloudSendState {
    val files: List<File>

    data object Idle : CloudSendState {
        override val files: List<File> = emptyList()
    }

    /** Working on item [index] of [count]; [fraction] is that item's progress (upload, then send). */
    data class Sending(override val files: List<File>, val index: Int, val count: Int, val fraction: Float) : CloudSendState {
        val overall: Float get() = ((index + fraction) / count).coerceIn(0f, 1f)
    }

    data class Sent(override val files: List<File>) : CloudSendState

    /** Stopped at item [sentCount] (the ones before it arrived). */
    data class Failed(
        override val files: List<File>,
        val sentCount: Int,
        val problem: CloudProblem,
        val details: String,
    ) : CloudSendState
}

/**
 * Sends results to the owner's WhatsApp through the Cloud API, one file at a time and in order,
 * each upload followed by its send (CLAUDE.md 13.4). Runs in the app scope, so it keeps going while
 * the user moves between screens.
 */
class CloudSender(
    private val appContext: Context,
    private val scope: CoroutineScope,
    private val settings: CloudSettingsRepo,
    createClient: () -> WhatsAppCloudClient,
) {
    // Built on first use: no HTTP client exists until Cloud delivery is used.
    private val client by lazy(createClient)

    private val _state = MutableStateFlow<CloudSendState>(CloudSendState.Idle)
    val state: StateFlow<CloudSendState> = _state.asStateFlow()

    private var job: Job? = null

    /** Uploads and sends [items] in order, starting at [from] (to carry on after an error). */
    fun send(items: List<OutputItem>, from: Int = 0) {
        job?.cancel()
        val files = items.map { it.file }
        _state.value = CloudSendState.Sending(files, from, items.size, 0f)
        job = scope.launch {
            var index = from
            try {
                items.forEach(::checkSize)
                val config = settings.config()
                while (index < items.size) {
                    val item = items[index]
                    val current = index
                    AppLog.i("Cloud: uploading ${item.label} (${current + 1}/${items.size}, ${item.sizeBytes} bytes)")
                    val mediaId = client.uploadMedia(config, item.file, item.mimeType) { uploaded ->
                        progress(files, current, uploaded * UPLOAD_SHARE)
                    }
                    val messageId = client.sendMedia(config, mediaId, item.mimeType)
                    AppLog.i("Cloud: sent ${item.label} to ${PhoneNumbers.mask(config.ownerNumber)} ($messageId)")
                    index++
                    progress(files, index, 0f)
                }
                _state.value = CloudSendState.Sent(files)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                AppLog.e("Cloud: sending stopped at item ${index + 1} of ${items.size}", e)
                _state.value = CloudSendState.Failed(
                    files = files,
                    sentCount = index,
                    problem = CloudErrors.describe(e),
                    details = CrashReporter.errorReport(appContext, "Send via Cloud", e),
                )
            }
        }
    }

    fun cancel() {
        job?.cancel()
        job = null
        _state.value = CloudSendState.Idle
        AppLog.i("Cloud: sending cancelled")
    }

    /** Sends the test text message. Throws when it fails; marks Cloud delivery as working when it works. */
    suspend fun testConnection() {
        val config = settings.config()
        AppLog.i("Cloud: test message to ${PhoneNumbers.mask(config.ownerNumber)}")
        client.sendText(config, TEST_MESSAGE)
        settings.markVerified()
    }

    /** Thread-safe: upload progress arrives on OkHttp's threads, maybe after a cancel. */
    private fun progress(files: List<File>, index: Int, fraction: Float) = _state.update { state ->
        if (state is CloudSendState.Sending && state.files == files) state.copy(index = index, fraction = fraction) else state
    }

    private fun checkSize(item: OutputItem) {
        val isVideo = CloudRequests.messageType(item.mimeType) == "video"
        val limit = if (isVideo) StatusSpec.CLOUD_MAX_BYTES else StatusSpec.CLOUD_MAX_IMAGE_BYTES
        if (item.sizeBytes > limit) {
            throw CloudLimitException(
                // Meta's limits are decimal megabytes (16 MB = 16,000,000 bytes).
                "${item.label} is ${formatMegabytes(item.sizeBytes)}, over the Cloud API's ${limit / 1_000_000} MB " +
                    "limit. " + if (isVideo) "Optimize it again in shorter parts." else "Use Photo as video.",
            )
        }
    }

    private companion object {
        const val TEST_MESSAGE = "Crisp Status connected"

        // Most of an item's time is the upload; the send request is quick.
        const val UPLOAD_SHARE = 0.95f
    }
}
