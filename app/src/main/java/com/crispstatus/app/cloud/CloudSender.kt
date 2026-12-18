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
import java.util.concurrent.TimeUnit

/** Where "Send via Cloud" is. [files] says which result it belongs to. */
sealed interface CloudSendState {
    val files: List<File>

    data object Idle : CloudSendState {
        override val files: List<File> = emptyList()
    }

    /**
     * Working on item [index] of [count]; [fraction] is that item's progress (upload, then send).
     * [checking]: asking Meta's health check first.
     */
    data class Sending(
        override val files: List<File>,
        val index: Int,
        val count: Int,
        val fraction: Float,
        val checking: Boolean = false,
    ) : CloudSendState {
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

/** What Test connection found (CLAUDE.md 13.4.1). */
sealed interface CloudTestOutcome {
    /** Meta blocks sending: no test message was sent. */
    data class Blocked(val health: CloudHealth) : CloudTestOutcome

    /** Meta accepted the test message. That doesn't prove it arrives: the owner confirms. */
    data class Accepted(val health: CloudHealth) : CloudTestOutcome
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
        _state.value = CloudSendState.Sending(files, from, items.size, 0f, checking = true)
        job = scope.launch {
            var index = from
            try {
                items.forEach(::checkSize)
                val config = settings.config()
                val health = health(config, maxAgeMillis = HEALTH_CACHE_MS)
                if (health.blocked) throw CloudBlockedException(health)
                progress(files, index, 0f)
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

    /**
     * Asks Meta's health check, then sends the test text message unless sending is blocked. Throws
     * when a request fails. Never turns Cloud delivery on: the owner confirms the message arrived.
     */
    suspend fun testConnection(): CloudTestOutcome {
        val config = settings.config()
        val health = health(config, maxAgeMillis = 0)
        if (health.blocked) {
            settings.setVerified(false)
            return CloudTestOutcome.Blocked(health)
        }
        AppLog.i("Cloud: test message to ${PhoneNumbers.mask(config.ownerNumber)}")
        client.sendText(config, TEST_MESSAGE)
        return CloudTestOutcome.Accepted(health)
    }

    /** The owner saw the test message arrive: Cloud delivery turns on. */
    suspend fun confirmArrived() = settings.setVerified(true)

    private var cachedHealth: CachedHealth? = null

    /** Meta's health check, reused for [maxAgeMillis] for the same number. Main thread only. */
    private suspend fun health(config: CloudConfig, maxAgeMillis: Long): CloudHealth {
        val now = System.currentTimeMillis()
        cachedHealth?.takeIf { it.phoneNumberId == config.phoneNumberId && now - it.atMillis < maxAgeMillis }
            ?.let { return it.health }
        val health = client.health(config)
        AppLog.i("Cloud: health check ${health.status}")
        cachedHealth = CachedHealth(config.phoneNumberId, now, health)
        return health
    }

    private class CachedHealth(val phoneNumberId: String, val atMillis: Long, val health: CloudHealth)

    /** Thread-safe: upload progress arrives on OkHttp's threads, maybe after a cancel. */
    private fun progress(files: List<File>, index: Int, fraction: Float) = _state.update { state ->
        if (state is CloudSendState.Sending && state.files == files) {
            state.copy(index = index, fraction = fraction, checking = false)
        } else {
            state
        }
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

        val HEALTH_CACHE_MS = TimeUnit.MINUTES.toMillis(StatusSpec.CLOUD_HEALTH_CACHE_MINUTES.toLong())
    }
}
