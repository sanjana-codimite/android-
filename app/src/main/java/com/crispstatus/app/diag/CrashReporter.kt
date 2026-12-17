package com.crispstatus.app.diag

import android.content.Context
import android.os.Build
import android.os.Process
import com.crispstatus.app.BuildConfig
import com.crispstatus.app.R
import java.io.File
import java.util.Date
import kotlin.system.exitProcess

/**
 * Writes a crash report to filesDir/crash.txt (never uploaded) and builds error reports that the
 * owner can copy and paste. Reports contain file names at most, never full media paths.
 */
object CrashReporter {
    private const val FILE_NAME = "crash.txt"
    private const val LOG_LINES_IN_REPORT = 50

    fun install(context: Context) {
        val appContext = context.applicationContext
        val previous = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, error ->
            try {
                val report = buildString {
                    appendLine("Crash report, ${Date()}")
                    appendLine(deviceSummary(appContext))
                    appendLine("Thread: ${thread.name}")
                    appendLine()
                    appendLine(Redact.paths(error.stackTraceToString()))
                    appendLine("Recent log:")
                    AppLog.lines().takeLast(LOG_LINES_IN_REPORT).forEach(::appendLine)
                }
                File(appContext.filesDir, FILE_NAME).writeText(report)
            } catch (_: Throwable) {
                // Never let the report itself hide the original crash.
            }
            // Let the app crash normally.
            if (previous != null) {
                previous.uncaughtException(thread, error)
            } else {
                Process.killProcess(Process.myPid())
                exitProcess(10)
            }
        }
    }

    /** The report from the last crash, or null. Reads a small file: call off the main thread. */
    fun pendingReport(context: Context): String? =
        File(context.filesDir, FILE_NAME).takeIf { it.exists() }?.readText()

    fun clear(context: Context) {
        File(context.filesDir, FILE_NAME).delete()
    }

    fun deviceSummary(context: Context): String = """
        App: ${context.getString(R.string.app_name)} ${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})
        Android: ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})
        Device: ${Build.MANUFACTURER} ${Build.MODEL}
    """.trimIndent()

    /** Details for an error shown in the UI, for the "Copy details" button. */
    fun errorReport(context: Context, what: String, error: Throwable?): String = buildString {
        appendLine(what)
        appendLine(deviceSummary(context))
        if (error != null) {
            appendLine()
            appendLine(Redact.paths(error.stackTraceToString()))
        }
        appendLine("Recent log:")
        AppLog.lines().takeLast(LOG_LINES_IN_REPORT).forEach(::appendLine)
    }
}
