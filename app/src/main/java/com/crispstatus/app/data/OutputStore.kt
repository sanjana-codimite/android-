package com.crispstatus.app.data

import android.content.Context
import android.net.Uri
import android.os.storage.StorageManager
import androidx.core.content.FileProvider
import com.crispstatus.app.diag.AppLog
import java.io.File
import java.io.IOException
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.TimeUnit

/** One finished file, ready to share or save. */
data class OutputItem(
    val file: File,
    val mimeType: String,
    val label: String,
    val sizeBytes: Long,
    val durationMs: Long?,
    val videoBitrateBps: Int?,
    val width: Int,
    val height: Int,
    /** Still bigger than the size budget after the retries: WhatsApp may compress it more. */
    val overBudget: Boolean,
)

/** Output files in cacheDir/out, shared through a FileProvider. */
class OutputStore(private val context: Context) {
    val outDir: File get() = File(context.cacheDir, OUT_DIR).apply { mkdirs() }

    /** Scratch files (rendered photo frames); emptied at every app start. */
    val workDir: File get() = File(context.cacheDir, WORK_DIR).apply { mkdirs() }

    fun newJobStamp(): String = SimpleDateFormat("yyyyMMdd-HHmmss", Locale.US).format(Date())

    fun outputFile(stamp: String, name: String): File = File(outDir, "${stamp}_$name")

    /** Space available for outputs, counting cached data Android can clear for us. */
    fun freeBytes(): Long = try {
        val storage = context.getSystemService(StorageManager::class.java)
        storage.getAllocatableBytes(storage.getUuidForPath(context.cacheDir))
    } catch (_: IOException) {
        context.cacheDir.usableSpace
    }

    fun uriFor(file: File): Uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)

    /** Deletes outputs older than 24 h and all scratch files. Call off the main thread. */
    fun clearOldFiles() {
        val cutoff = System.currentTimeMillis() - TimeUnit.HOURS.toMillis(OUTPUT_MAX_AGE_HOURS)
        val old = outDir.listFiles().orEmpty().filter { it.lastModified() < cutoff }
        old.forEach { it.delete() }
        workDir.deleteRecursively()
        if (old.isNotEmpty()) AppLog.i("Deleted ${old.size} old output file(s)")
    }

    private companion object {
        const val OUT_DIR = "out"
        const val WORK_DIR = "work"
        const val OUTPUT_MAX_AGE_HOURS = 24L
    }
}
