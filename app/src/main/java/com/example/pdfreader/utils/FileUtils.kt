package com.example.pdfreader.utils

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.StatFs
import android.provider.OpenableColumns
import androidx.core.content.FileProvider
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.IOException
import java.security.MessageDigest
import java.text.DecimalFormat
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

object FileUtils {

    private const val TAG = "FileUtils"
    private val PDF_MAGIC = byteArrayOf(0x25, 0x50, 0x44, 0x46, 0x2D) // %PDF-

    fun pdfStorageDir(context: Context): File {
        return File(context.filesDir, "pdfs").apply { if (!exists()) mkdirs() }
    }

    fun exportsDir(context: Context): File {
        return File(context.filesDir, "exports").apply { if (!exists()) mkdirs() }
    }

    fun thumbnailCacheDir(context: Context): File {
        return File(context.cacheDir, "thumbnails").apply { if (!exists()) mkdirs() }
    }

    fun sharedCacheDir(context: Context): File {
        return File(context.cacheDir, "shared").apply { if (!exists()) mkdirs() }
    }

    fun sanitizeFileName(raw: String, ensurePdfExtension: Boolean = true): String {
        val withoutTraversal = raw
            .replace(Regex("[\\u0000-\\u001F]"), "")
            .replace(Regex("[\\\\/:*?\"<>|]"), "_")
            .replace(Regex("\\.{2,}"), "_")
            .trim()
            .trim('.', '_', ' ')
            .take(120)
        val cleaned = withoutTraversal.ifBlank { "document" }
        return if (ensurePdfExtension && !cleaned.endsWith(".pdf", ignoreCase = true)) {
            "$cleaned.pdf"
        } else {
            cleaned
        }
    }

    fun uniqueFile(dir: File, desiredName: String): File {
        if (!dir.exists()) dir.mkdirs()
        val safeName = sanitizeFileName(desiredName, ensurePdfExtension = desiredName.endsWith(".pdf", true))
        val dotIndex = safeName.lastIndexOf('.')
        val base = if (dotIndex > 0) safeName.substring(0, dotIndex) else safeName
        val ext = if (dotIndex > 0) safeName.substring(dotIndex) else ""
        var candidate = File(dir, safeName)
        var counter = 1
        while (candidate.exists()) {
            candidate = File(dir, "${base}_$counter$ext")
            counter++
        }
        return candidate
    }

    fun queryDisplayName(context: Context, uri: Uri): String {
        return try {
            context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val idx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    if (idx >= 0) cursor.getString(idx) else null
                } else null
            } ?: uri.lastPathSegment?.substringAfterLast('/') ?: "Imported_${System.currentTimeMillis()}.pdf"
        } catch (e: Exception) {
            AppLogger.w(TAG, "Could not query display name for uri", e)
            "Imported_${System.currentTimeMillis()}.pdf"
        }
    }

    fun queryFileSize(context: Context, uri: Uri): Long {
        return try {
            context.contentResolver.query(uri, arrayOf(OpenableColumns.SIZE), null, null, null)?.use { c ->
                if (c.moveToFirst()) {
                    val idx = c.getColumnIndex(OpenableColumns.SIZE)
                    if (idx >= 0 && !c.isNull(idx)) c.getLong(idx) else 0L
                } else 0L
            } ?: 0L
        } catch (_: Throwable) {
            0L
        }
    }

    fun isUriReadable(context: Context, uri: Uri): Boolean {
        return try {
            context.contentResolver.openFileDescriptor(uri, "r")?.use { true } ?: false
        } catch (_: Throwable) {
            false
        }
    }

    fun isValidPdfUri(context: Context, uri: Uri): Boolean {
        return try {
            val header = ByteArray(1024)
            val read = context.contentResolver.openInputStream(uri)?.use { it.read(header) } ?: -1
            containsPdfMagic(header, read)
        } catch (e: Exception) {
            AppLogger.w(TAG, "Failed validating PDF header from URI", e)
            false
        }
    }

    /**
     * Validates that a file begins with the standard PDF header (%PDF-) within the first 1024 bytes.
     */
    fun isValidPdfFile(file: File): Boolean {
        if (!file.exists() || !file.isFile || file.length() < 8L) return false
        return try {
            val header = ByteArray(1024)
            val read = FileInputStream(file).use { it.read(header) }
            containsPdfMagic(header, read)
        } catch (e: Exception) {
            AppLogger.e(TAG, "Failed validating PDF header", e)
            false
        }
    }

    private fun containsPdfMagic(header: ByteArray, read: Int): Boolean {
        if (read < PDF_MAGIC.size) return false
        for (i in 0..(read - PDF_MAGIC.size)) {
            var match = true
            for (j in PDF_MAGIC.indices) {
                if (header[i + j] != PDF_MAGIC[j]) {
                    match = false
                    break
                }
            }
            if (match) return true
        }
        return false
    }

    /**
     * Computes a fast, stable duplicate-detection fingerprint (SHA-256 of first 16KB + total size).
     */
    fun computeFileFingerprint(file: File): String? {
        if (!file.exists() || !file.isFile) return null
        return try {
            val digest = MessageDigest.getInstance("SHA-256")
            val buffer = ByteArray(16 * 1024)
            val read = FileInputStream(file).use { it.read(buffer) }
            if (read > 0) digest.update(buffer, 0, read)
            digest.update(file.length().toString().toByteArray())
            digest.digest().joinToString("") { "%02x".format(it) }
        } catch (_: Throwable) {
            null
        }
    }

    fun computeUriFingerprint(context: Context, uri: Uri, knownSize: Long): String? {
        return try {
            val digest = MessageDigest.getInstance("SHA-256")
            val buffer = ByteArray(16 * 1024)
            val read = context.contentResolver.openInputStream(uri)?.use { it.read(buffer) } ?: -1
            if (read <= 0) return null
            digest.update(buffer, 0, read)
            val size = if (knownSize > 0L) knownSize else queryFileSize(context, uri)
            digest.update(size.toString().toByteArray())
            digest.digest().joinToString("") { "%02x".format(it) }
        } catch (_: Throwable) {
            null
        }
    }

    fun availableStorageBytes(dir: File): Long {
        return try {
            val target = if (dir.exists()) dir else dir.parentFile ?: dir
            StatFs(target.absolutePath).availableBytes
        } catch (_: Throwable) {
            Long.MAX_VALUE
        }
    }

    fun hasEnoughStorageSpace(dir: File, requiredBytes: Long, safetyBufferBytes: Long = 2L * 1024 * 1024): Boolean {
        val needed = requiredBytes.coerceAtLeast(0L) + safetyBufferBytes
        return availableStorageBytes(dir) >= needed
    }

    /**
     * Copies a content Uri safely into a target File using atomic temp file replacement,
     * pre-flight storage space checks, and clean temp cleanup on failure.
     */
    @Throws(IOException::class)
    fun copyUriToFile(context: Context, uri: Uri, destination: File) {
        val parentDir = destination.parentFile ?: context.filesDir
        val expectedSize = queryFileSize(context, uri)
        if (expectedSize > 0L && !hasEnoughStorageSpace(parentDir, expectedSize)) {
            throw IOException("ENOSPC: Not enough free storage space to import this PDF.")
        }

        val tempFile = File(parentDir, "${destination.name}.tmp")
        try {
            val input = context.contentResolver.openInputStream(uri)
                ?: throw IOException("Unable to open input stream for selected file")
            input.use { inStream ->
                FileOutputStream(tempFile).use { outStream ->
                    inStream.copyTo(outStream, bufferSize = 16 * 1024)
                    outStream.flush()
                }
            }
            if (destination.exists()) destination.delete()
            if (!tempFile.renameTo(destination)) {
                tempFile.copyTo(destination, overwrite = true)
                tempFile.delete()
            }
        } catch (e: Exception) {
            if (tempFile.exists()) tempFile.delete()
            throw e
        }
    }

    @Throws(IOException::class)
    fun copyFileToUri(context: Context, source: File, destinationUri: Uri) {
        val out = context.contentResolver.openOutputStream(destinationUri)
            ?: throw IOException("Unable to open destination for export")
        out.use { outStream ->
            FileInputStream(source).use { inStream ->
                inStream.copyTo(outStream, bufferSize = 16 * 1024)
                outStream.flush()
            }
        }
    }

    fun getFileProviderUri(context: Context, file: File): Uri {
        return FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
    }

    fun createSharePdfIntent(context: Context, file: File, title: String): Intent {
        val uri = getFileProviderUri(context, file)
        return Intent(Intent.ACTION_SEND).apply {
            type = "application/pdf"
            putExtra(Intent.EXTRA_STREAM, uri)
            putExtra(Intent.EXTRA_SUBJECT, title)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
    }

    fun createShareUriPdfIntent(uri: Uri, title: String): Intent {
        return Intent(Intent.ACTION_SEND).apply {
            type = "application/pdf"
            putExtra(Intent.EXTRA_STREAM, uri)
            putExtra(Intent.EXTRA_SUBJECT, title)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
    }

    fun createShareImageIntent(context: Context, imageFile: File, title: String): Intent {
        val uri = getFileProviderUri(context, imageFile)
        return Intent(Intent.ACTION_SEND).apply {
            type = "image/png"
            putExtra(Intent.EXTRA_STREAM, uri)
            putExtra(Intent.EXTRA_SUBJECT, title)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
    }

    fun formatFileSize(bytes: Long): String {
        if (bytes <= 0L) return "0 B"
        val units = arrayOf("B", "KB", "MB", "GB")
        val digitGroups = (Math.log10(bytes.toDouble()) / Math.log10(1024.0)).toInt().coerceIn(0, units.lastIndex)
        val value = bytes / Math.pow(1024.0, digitGroups.toDouble())
        return "${DecimalFormat("#,##0.#").format(value)} ${units[digitGroups]}"
    }

    fun formatDate(timestamp: Long): String {
        if (timestamp <= 0L) return "Not opened yet"
        val now = System.currentTimeMillis()
        val diff = now - timestamp
        return when {
            diff < 60_000L -> "Just now"
            diff < 3_600_000L -> "${diff / 60_000L}m ago"
            diff < 86_400_000L -> "${diff / 3_600_000L}h ago"
            diff < 7 * 86_400_000L -> "${diff / 86_400_000L}d ago"
            else -> SimpleDateFormat("MMM d, yyyy", Locale.getDefault()).format(Date(timestamp))
        }
    }

    fun formatDateTime(timestamp: Long): String {
        if (timestamp <= 0L) return "—"
        return SimpleDateFormat("MMM d, yyyy · HH:mm", Locale.getDefault()).format(Date(timestamp))
    }

    fun formatReadingDuration(totalSeconds: Long): String {
        if (totalSeconds <= 0L) return "0m"
        val hours = totalSeconds / 3600L
        val minutes = (totalSeconds % 3600L) / 60L
        return when {
            hours > 0L && minutes > 0L -> "${hours}h ${minutes}m"
            hours > 0L -> "${hours}h"
            minutes > 0L -> "${minutes}m"
            else -> "${totalSeconds}s"
        }
    }

    fun dateKeyFor(timeMillis: Long = System.currentTimeMillis()): String {
        return SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date(timeMillis))
    }

    fun last7DayKeysWithLabels(): List<Pair<String, String>> {
        val keyFmt = SimpleDateFormat("yyyy-MM-dd", Locale.US)
        val dayFmt = SimpleDateFormat("EEE", Locale.getDefault())
        val cal = Calendar.getInstance()
        cal.add(Calendar.DAY_OF_YEAR, -6)
        return (0 until 7).map {
            val d = cal.time
            val pair = keyFmt.format(d) to dayFmt.format(d)
            cal.add(Calendar.DAY_OF_YEAR, 1)
            pair
        }
    }

    fun cleanBookTitle(rawName: String): String {
        return rawName
            .removeSuffix(".pdf")
            .removeSuffix(".PDF")
            .replace('_', ' ')
            .trim()
            .ifBlank { "Untitled Book" }
    }

    fun calculateCacheSizeBytes(context: Context): Long {
        fun dirSize(dir: File): Long {
            if (!dir.exists()) return 0L
            return dir.walkTopDown().filter { it.isFile }.sumOf { it.length() }
        }
        return dirSize(thumbnailCacheDir(context)) + dirSize(sharedCacheDir(context))
    }

    fun clearAppCache(context: Context): Long {
        val before = calculateCacheSizeBytes(context)
        thumbnailCacheDir(context).listFiles()?.forEach { it.deleteRecursively() }
        sharedCacheDir(context).listFiles()?.forEach { it.deleteRecursively() }
        return before
    }
}
