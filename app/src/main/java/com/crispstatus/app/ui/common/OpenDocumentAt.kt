package com.crispstatus.app.ui.common

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.DocumentsContract
import androidx.activity.result.contract.ActivityResultContracts

/**
 * The system file picker (SAF), asked to open at [initialUri]. Android treats the folder as a hint:
 * some phones open elsewhere or hide the folder, and the owner then browses there by hand.
 */
class OpenDocumentAt(private val initialUri: Uri) : ActivityResultContracts.OpenDocument() {
    override fun createIntent(context: Context, input: Array<String>): Intent =
        super.createIntent(context, input).putExtra(DocumentsContract.EXTRA_INITIAL_URI, initialUri)

    companion object {
        private const val EXTERNAL_STORAGE_AUTHORITY = "com.android.externalstorage.documents"

        /** A folder on the phone's main shared storage, for example "Android/media/…". */
        fun folder(relativePath: String): Uri =
            DocumentsContract.buildDocumentUri(EXTERNAL_STORAGE_AUTHORITY, "primary:$relativePath")
    }
}
