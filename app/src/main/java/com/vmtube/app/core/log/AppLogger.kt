package com.vmtube.app.core.log

import android.content.Context
import android.util.Log
import java.io.File
import java.io.PrintWriter
import java.io.StringWriter
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class AppLogger(baseLogsDir: File) {
    constructor(context: Context) : this(File(context.filesDir, "logs"))

    private val logsDir = baseLogsDir.apply { mkdirs() }
    private val appLogFile = File(logsDir, "app.log")
    private val crashLogFile = File(logsDir, "crash.log")
    private val lock = Any()
    private val timeFormat = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US)

    fun installUncaughtExceptionHandler() {
        val previous = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, throwable ->
            try {
                val sw = StringWriter()
                throwable.printStackTrace(PrintWriter(sw))
                appendLine(
                    crashLogFile,
                    "FATAL",
                    "Uncaught-${thread.name}",
                    sw.toString()
                )
            } catch (_: Throwable) {
                // Ignore logging failures during crash
            } finally {
                previous?.uncaughtException(thread, throwable)
            }
        }
    }

    fun info(tag: String, message: String) {
        runCatching { Log.i(tag, message) }
        appendLine(appLogFile, "INFO", tag, message)
    }

    fun warn(tag: String, message: String, error: Throwable? = null) {
        runCatching { Log.w(tag, message, error) }
        val full = if (error != null) "$message (${error.javaClass.simpleName}: ${error.message})" else message
        appendLine(appLogFile, "WARN", tag, full)
    }

    fun error(tag: String, message: String, error: Throwable? = null) {
        runCatching { Log.e(tag, message, error) }
        val details = if (error != null) {
            val sw = StringWriter()
            error.printStackTrace(PrintWriter(sw))
            "$message\n$sw"
        } else {
            message
        }
        appendLine(appLogFile, "ERROR", tag, details)
    }

    fun readAppLog(): String = synchronized(lock) {
        if (!appLogFile.exists()) "" else appLogFile.readText()
    }

    fun readCrashLog(): String = synchronized(lock) {
        if (!crashLogFile.exists()) "" else crashLogFile.readText()
    }

    fun clearLogs() = synchronized(lock) {
        runCatching { appLogFile.writeText("") }
        runCatching { crashLogFile.writeText("") }
    }

    private fun appendLine(file: File, level: String, tag: String, message: String) {
        synchronized(lock) {
            runCatching {
                if (file.exists() && file.length() > MAX_LOG_BYTES) {
                    val tail = file.readText().takeLast((MAX_LOG_BYTES / 2).toInt())
                    file.writeText("--- truncated ---\n$tail")
                }
                val stamp = timeFormat.format(Date())
                file.appendText("[$stamp] [$level/$tag] $message\n")
            }
        }
    }

    companion object {
        private const val MAX_LOG_BYTES = 512L * 1024L
    }
}
