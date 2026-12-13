package com.example.pdfreader.utils

import android.util.Log
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.CopyOnWriteArrayList

/**
 * Structured, privacy-safe application logger.
 * Never logs PDF passwords or raw document text content.
 */
object AppLogger {
    private const val TAG_PREFIX = "PdfReader"
    private const val MAX_ENTRIES = 200

    data class LogEntry(
        val timestamp: Long,
        val level: String,
        val tag: String,
        val message: String,
        val errorClass: String? = null
    )

    private val entries = CopyOnWriteArrayList<LogEntry>()
    private val sensitivePattern = Regex(
        pattern = "(password|passwd|pwd|secret|token)\\s*[:=]\\s*\\S+",
        option = RegexOption.IGNORE_CASE
    )

    private fun sanitize(message: String): String {
        return sensitivePattern.replace(message, "$1=[REDACTED]")
    }

    fun d(tag: String, message: String) {
        val safe = sanitize(message)
        runCatching { Log.d("$TAG_PREFIX/$tag", safe) }
        record("DEBUG", tag, safe, null)
    }

    fun i(tag: String, message: String) {
        val safe = sanitize(message)
        runCatching { Log.i("$TAG_PREFIX/$tag", safe) }
        record("INFO", tag, safe, null)
    }

    fun w(tag: String, message: String, throwable: Throwable? = null) {
        val safe = sanitize(message)
        runCatching { Log.w("$TAG_PREFIX/$tag", safe, throwable) }
        record("WARN", tag, safe, throwable?.javaClass?.simpleName)
    }

    fun e(tag: String, message: String, throwable: Throwable? = null) {
        val safe = sanitize(message)
        runCatching { Log.e("$TAG_PREFIX/$tag", safe, throwable) }
        record("ERROR", tag, safe, throwable?.javaClass?.simpleName)
    }

    private fun record(level: String, tag: String, message: String, errorClass: String?) {
        entries.add(LogEntry(System.currentTimeMillis(), level, tag, message, errorClass))
        while (entries.size > MAX_ENTRIES) {
            entries.removeAt(0)
        }
    }

    fun recentErrors(): List<LogEntry> = entries.filter { it.level == "ERROR" || it.level == "WARN" }

    fun allLogs(): List<LogEntry> = entries.toList()

    fun formatTimestamp(ms: Long): String {
        val fmt = SimpleDateFormat("HH:mm:ss", Locale.getDefault())
        return fmt.format(Date(ms))
    }

    fun clear() {
        entries.clear()
    }
}
