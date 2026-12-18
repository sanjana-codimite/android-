package com.crispstatus.app.data

import android.content.Context
import com.crispstatus.app.diag.AppLog
import com.crispstatus.app.domain.FileStats
import com.crispstatus.app.domain.LabRow
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.SerializationException
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json
import java.io.File
import java.io.IOException

/**
 * The Quality lab results table (CLAUDE.md Phase 8), kept on the phone in filesDir/lab_results.json.
 * It holds numbers and file names only, never media paths.
 */
class LabStore(context: Context, scope: CoroutineScope) {
    private val file = File(context.filesDir, FILE_NAME)
    private val mutex = Mutex()
    private val json = Json { ignoreUnknownKeys = true }
    private val serializer = ListSerializer(LabRow.serializer())

    private val _rows = MutableStateFlow<List<LabRow>>(emptyList())

    /** Newest first. */
    val rows: StateFlow<List<LabRow>> = _rows.asStateFlow()

    init {
        scope.launch { mutex.withLock { _rows.value = read() } }
    }

    suspend fun add(newRows: List<LabRow>) = update { newRows + it }

    /** Records WhatsApp's copy of the row [id]. */
    suspend fun setCopy(id: String, copy: FileStats) = update { rows ->
        rows.map { if (it.id == id) it.copy(copy = copy) else it }
    }

    suspend fun clear() = update { emptyList() }

    private suspend fun update(change: (List<LabRow>) -> List<LabRow>) = mutex.withLock {
        val updated = change(_rows.value)
        _rows.value = updated
        withContext(Dispatchers.IO) {
            try {
                file.writeText(json.encodeToString(serializer, updated))
            } catch (e: IOException) {
                AppLog.e("Lab results could not be saved", e)
            }
        }
    }

    private suspend fun read(): List<LabRow> = withContext(Dispatchers.IO) {
        if (!file.exists()) return@withContext emptyList()
        try {
            json.decodeFromString(serializer, file.readText())
        } catch (e: IOException) {
            AppLog.e("Lab results could not be read", e)
            emptyList()
        } catch (e: SerializationException) {
            AppLog.e("Lab results are damaged; starting a new table", e)
            emptyList()
        } catch (e: IllegalArgumentException) {
            AppLog.e("Lab results are damaged; starting a new table", e)
            emptyList()
        }
    }

    private companion object {
        const val FILE_NAME = "lab_results.json"
    }
}
