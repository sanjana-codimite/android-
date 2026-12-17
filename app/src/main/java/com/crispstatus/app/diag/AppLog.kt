package com.crispstatus.app.diag

import android.util.Log
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Keeps the last [MAX_LINES] log lines in memory (never on disk) for the hidden Debug info screen. */
object AppLog {
    private const val MAX_LINES = 200
    private const val TAG = "CrispStatus"

    private val lines = ArrayDeque<String>()
    private val timeFormat = SimpleDateFormat("HH:mm:ss.SSS", Locale.US)

    fun i(message: String) = add('I', message, null)

    fun w(message: String, error: Throwable? = null) = add('W', message, error)

    fun e(message: String, error: Throwable? = null) = add('E', message, error)

    fun lines(): List<String> = synchronized(lines) { lines.toList() }

    private fun add(level: Char, message: String, error: Throwable?) {
        val text = Redact.paths(
            if (error == null) message else "$message (${error.javaClass.simpleName}: ${error.message})",
        )
        when (level) {
            'E' -> Log.e(TAG, text, error)
            'W' -> Log.w(TAG, text, error)
            else -> Log.i(TAG, text)
        }
        synchronized(lines) {
            lines.addLast("${timeFormat.format(Date())} $level $text")
            while (lines.size > MAX_LINES) lines.removeFirst()
        }
    }
}
