package com.crispstatus.app.share

import android.content.ContentResolver
import android.content.Intent
import android.net.Uri
import androidx.core.content.IntentCompat
import com.crispstatus.app.diag.AppLog
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** Media shared into the app ("Share → app" in the gallery). A video wins over photos. */
data class IncomingMedia(val video: Uri?, val photos: List<Uri>)

/** Holds shared media until the Video or Photo screen takes it. */
class ShareInbox {
    private val _pending = MutableStateFlow<IncomingMedia?>(null)
    val pending: StateFlow<IncomingMedia?> = _pending.asStateFlow()

    /** Reads an ACTION_SEND / ACTION_SEND_MULTIPLE intent. Other intents are ignored. */
    fun receive(intent: Intent, resolver: ContentResolver) {
        val uris = when (intent.action) {
            Intent.ACTION_SEND -> listOfNotNull(IntentCompat.getParcelableExtra(intent, Intent.EXTRA_STREAM, Uri::class.java))
            Intent.ACTION_SEND_MULTIPLE ->
                IntentCompat.getParcelableArrayListExtra(intent, Intent.EXTRA_STREAM, Uri::class.java).orEmpty()
            else -> return
        }
        val typed = uris.map { uri ->
            val type = try {
                resolver.getType(uri)
            } catch (_: Exception) {
                null
            }
            uri to (type ?: intent.type.orEmpty())
        }
        val video = typed.firstOrNull { (_, type) -> type.startsWith("video/") }?.first
        val photos = typed.filter { (_, type) -> type.startsWith("image/") }.map { it.first }
        if (video == null && photos.isEmpty()) {
            AppLog.w("Shared item is not a video or an image")
            return
        }
        AppLog.i("Received ${uris.size} shared item(s)")
        _pending.value = IncomingMedia(video, photos)
    }

    fun takeVideo(): Uri? {
        val video = _pending.value?.video ?: return null
        _pending.value = null
        return video
    }

    fun takePhotos(): List<Uri> {
        val pending = _pending.value ?: return emptyList()
        if (pending.video != null) return emptyList()
        _pending.value = null
        return pending.photos
    }
}
