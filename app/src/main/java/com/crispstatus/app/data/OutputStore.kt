package com.crispstatus.app.data

import android.content.ContentValues
import android.content.Context
import android.media.MediaScannerConnection
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.os.storage.StorageManager
import android.provider.MediaStore
import androidx.core.content.FileProvider
import com.crispstatus.app.R
import com.crispstatus.app.diag.AppLog
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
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

    /**
     * Copies [items] into the gallery: Movies/<app name> or Pictures/<app name>.
     * API 29+ needs no permission; API 26–28 needs WRITE_EXTERNAL_STORAGE, which the caller requests.
     * Returns the folder path shown to the user.
     */
    suspend fun saveToGallery(items: List<OutputItem>): String = withContext(Dispatchers.IO) {
        val album = context.getString(R.string.app_name)
        items.forEach { save(it, album) }
        AppLog.i("Saved ${items.size} file(s) to the gallery")
        val isVideo = items.first().mimeType.startsWith("video/")
        "${if (isVideo) Environment.DIRECTORY_MOVIES else Environment.DIRECTORY_PICTURES}/$album"
    }

    private fun save(item: OutputItem, album: String) {
        val isVideo = item.mimeType.startsWith("video/")
        val directory = if (isVideo) Environment.DIRECTORY_MOVIES else Environment.DIRECTORY_PICTURES
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val resolver = context.contentResolver
            val collection = if (isVideo) {
                MediaStore.Video.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
            } else {
                MediaStore.Images.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
            }
            val values = ContentValues().apply {
                put(MediaStore.MediaColumns.DISPLAY_NAME, item.file.name)
                put(MediaStore.MediaColumns.MIME_TYPE, item.mimeType)
                put(MediaStore.MediaColumns.RELATIVE_PATH, "$directory/$album")
                put(MediaStore.MediaColumns.IS_PENDING, 1)
            }
            val uri = resolver.insert(collection, values) ?: throw IOException("The gallery refused ${item.file.name}")
            try {
                val out = resolver.openOutputStream(uri) ?: throw IOException("Can't write ${item.file.name}")
                out.use { stream -> item.file.inputStream().use { it.copyTo(stream) } }
                values.clear()
                values.put(MediaStore.MediaColumns.IS_PENDING, 0)
                resolver.update(uri, values, null, null)
            } catch (e: Exception) {
                resolver.delete(uri, null, null)
                throw e
            }
        } else {
            @Suppress("DEPRECATION") // The documented way to reach the shared folders on API 26–28.
            val folder = File(Environment.getExternalStoragePublicDirectory(directory), album)
            if (!folder.isDirectory && !folder.mkdirs()) throw IOException("Can't create the $directory/$album folder")
            val target = File(folder, item.file.name)
            item.file.copyTo(target, overwrite = true)
            MediaScannerConnection.scanFile(context, arrayOf(target.absolutePath), arrayOf(item.mimeType), null)
        }
    }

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
