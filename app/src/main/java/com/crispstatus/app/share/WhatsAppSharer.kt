package com.crispstatus.app.share

import android.content.ClipData
import android.content.Context
import android.content.Intent
import com.crispstatus.app.data.OutputItem
import com.crispstatus.app.data.OutputStore

/** WhatsApp apps we can hand files to. Their package names are declared in the manifest's <queries>. */
enum class ShareTarget(val packageName: String, val label: String) {
    WHATSAPP("com.whatsapp", "WhatsApp"),
    WHATSAPP_BUSINESS("com.whatsapp.w4b", "WhatsApp Business"),
}

/**
 * Builds share intents for output files. Sharing only opens WhatsApp with the files attached;
 * the user picks "My status" there themselves.
 */
class WhatsAppSharer(private val context: Context, private val store: OutputStore) {

    fun installedTargets(): List<ShareTarget> =
        ShareTarget.entries.filter { context.packageManager.getLaunchIntentForPackage(it.packageName) != null }

    /** Sends [items] in order to [target], or to any app when [target] is null. */
    fun sendIntent(items: List<OutputItem>, target: ShareTarget?): Intent {
        require(items.isNotEmpty()) { "Nothing to share" }
        val uris = items.map { store.uriFor(it.file) }
        val mimeType = items.map { it.mimeType }.distinct().singleOrNull() ?: "*/*"
        val intent = if (uris.size == 1) {
            Intent(Intent.ACTION_SEND).putExtra(Intent.EXTRA_STREAM, uris.first())
        } else {
            Intent(Intent.ACTION_SEND_MULTIPLE).putParcelableArrayListExtra(Intent.EXTRA_STREAM, ArrayList(uris))
        }
        // ClipData makes the read grant cover every file, in order.
        intent.clipData = ClipData.newRawUri(null, uris.first()).apply {
            uris.drop(1).forEach { addItem(ClipData.Item(it)) }
        }
        intent.setType(mimeType).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        target?.let { intent.setPackage(it.packageName) }
        return intent
    }

    /** The system share sheet, for "Share elsewhere" and when WhatsApp isn't installed. */
    fun chooserIntent(items: List<OutputItem>): Intent = Intent.createChooser(sendIntent(items, null), null)
}
