package com.example.pdfreader.pdf.renderer

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.util.LruCache
import com.example.pdfreader.domain.model.PdfMetadata
import com.example.pdfreader.domain.model.PdfOutlineEntry
import com.example.pdfreader.utils.AppLogger
import com.example.pdfreader.utils.FileUtils
import com.example.pdfreader.utils.PdfError
import com.example.pdfreader.utils.toPdfError
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.encryption.InvalidPasswordException
import com.tom_roush.pdfbox.pdmodel.interactive.action.PDActionGoTo
import com.tom_roush.pdfbox.pdmodel.interactive.documentnavigation.destination.PDPageDestination
import com.tom_roush.pdfbox.pdmodel.interactive.documentnavigation.outline.PDOutlineItem
import com.tom_roush.pdfbox.rendering.ImageType
import com.tom_roush.pdfbox.rendering.PDFRenderer as PdfBoxRenderer
import com.tom_roush.pdfbox.text.PDFTextStripper
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.Closeable
import java.io.File
import java.io.FileOutputStream
import java.text.SimpleDateFormat
import java.util.Locale
import java.util.concurrent.locks.ReentrantLock
import kotlin.concurrent.withLock as withReentrantLock

sealed class PdfOpenResult {
    data class Success(val session: PdfSession) : PdfOpenResult()
    data class Failure(val error: PdfError) : PdfOpenResult()
}

data class PageDimensions(val widthPoints: Float, val heightPoints: Float)

data class PdfInspectionResult(
    val pageCount: Int,
    val isPasswordProtected: Boolean,
    val thumbnailPath: String?,
    val title: String?,
    val author: String?,
    val subject: String?,
    val isTextSearchable: Boolean?
)

/**
 * Thread-safe open PDF document session supporting both fast native Android PdfRenderer
 * (directly over File OR scoped-storage SAF ParcelFileDescriptor with zero file duplication)
 * and PDFBox fallback for password-protected PDFs.
 */
class PdfSession internal constructor(
    val file: File?,
    val contentUri: Uri?,
    val cacheKeyPrefix: String,
    val pageCount: Int,
    val isPasswordProtected: Boolean,
    internal val password: String?,
    private val nativeRenderer: PdfRenderer?,
    private val pfd: ParcelFileDescriptor?,
    private val pdfBoxDoc: PDDocument?,
    private val cache: LruCache<String, Bitmap>
) : Closeable {

    private val renderMutex = Mutex()
    private val ioLock = ReentrantLock()
    @Volatile
    private var closed = false

    fun getCachedBitmap(pageIndex: Int, targetWidthPx: Int): Bitmap? {
        if (closed || pageIndex !in 0 until pageCount) return null
        val bucketWidth = bucketizeWidth(targetWidthPx)
        val cacheKey = "${cacheKeyPrefix}_p${pageIndex}_w$bucketWidth"
        return cache.get(cacheKey)?.takeIf { !it.isRecycled }
    }

    suspend fun getPageDimensions(pageIndex: Int): PageDimensions = withContext(Dispatchers.IO) {
        if (closed || pageIndex !in 0 until pageCount) return@withContext PageDimensions(595f, 842f)
        renderMutex.withLock {
            ioLock.withReentrantLock {
                if (closed) return@withReentrantLock PageDimensions(595f, 842f)
                try {
                    nativeRenderer?.let { renderer ->
                        renderer.openPage(pageIndex).use { page ->
                            return@withReentrantLock PageDimensions(page.width.toFloat(), page.height.toFloat())
                        }
                    }
                    pdfBoxDoc?.let { doc ->
                        val box = doc.getPage(pageIndex).cropBox ?: doc.getPage(pageIndex).mediaBox
                        return@withReentrantLock PageDimensions(box.width, box.height)
                    }
                } catch (ce: CancellationException) {
                    throw ce
                } catch (e: Exception) {
                    AppLogger.w("PdfSession", "Failed reading dimensions for page $pageIndex", e)
                }
                PageDimensions(595f, 842f)
            }
        }
    }

    suspend fun renderPage(pageIndex: Int, targetWidthPx: Int): Result<Bitmap> = withContext(Dispatchers.IO) {
        if (closed) return@withContext Result.failure(IllegalStateException("PDF session closed"))
        if (pageIndex !in 0 until pageCount) {
            return@withContext Result.failure(IndexOutOfBoundsException("Invalid page $pageIndex"))
        }
        val bucketWidth = bucketizeWidth(targetWidthPx)
        val cacheKey = "${cacheKeyPrefix}_p${pageIndex}_w$bucketWidth"

        cache.get(cacheKey)?.takeIf { !it.isRecycled }?.let { cached ->
            return@withContext Result.success(cached)
        }

        renderMutex.withLock {
            ioLock.withReentrantLock {
                if (closed) return@withReentrantLock Result.failure(IllegalStateException("PDF session closed"))
                cache.get(cacheKey)?.takeIf { !it.isRecycled }?.let { cached ->
                    return@withReentrantLock Result.success(cached)
                }
                try {
                    val bitmap = if (nativeRenderer != null) {
                        nativeRenderer.openPage(pageIndex).use { page ->
                            val aspect = if (page.width > 0) page.height.toFloat() / page.width.toFloat() else 1.414f
                            val width = bucketWidth
                            val height = (width * aspect).toInt().coerceIn(160, 3200)
                            val bmp = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
                            val canvas = Canvas(bmp)
                            canvas.drawColor(Color.WHITE)
                            page.render(bmp, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                            bmp
                        }
                    } else if (pdfBoxDoc != null) {
                        val renderer = PdfBoxRenderer(pdfBoxDoc)
                        val box = pdfBoxDoc.getPage(pageIndex).cropBox ?: pdfBoxDoc.getPage(pageIndex).mediaBox
                        val scale = (bucketWidth.toFloat() / box.width.coerceAtLeast(1f)).coerceIn(0.25f, 3.0f)
                        renderer.renderImage(pageIndex, scale, ImageType.RGB)
                    } else {
                        throw IllegalStateException("No PDF renderer backend available")
                    }
                    cache.put(cacheKey, bitmap)
                    Result.success(bitmap)
                } catch (ce: CancellationException) {
                    throw ce
                } catch (oom: OutOfMemoryError) {
                    AppLogger.e("PdfSession", "OOM rendering page $pageIndex", oom)
                    cache.evictAll()
                    Result.failure(oom)
                } catch (e: Exception) {
                    AppLogger.e("PdfSession", "Error rendering page $pageIndex", e)
                    Result.failure(e)
                }
            }
        }
    }

    private fun bucketizeWidth(targetWidthPx: Int): Int {
        val clamped = targetWidthPx.coerceIn(160, 2048)
        return ((clamped + 63) / 64) * 64
    }

    override fun close() {
        ioLock.withReentrantLock {
            if (closed) return
            closed = true
            runCatching { nativeRenderer?.close() }
            runCatching { pfd?.close() }
            runCatching { pdfBoxDoc?.close() }
        }
    }
}

/**
 * Central PDF rendering, outline (Table of Contents), and metadata engine
 * with shared memory-bounded LRU bitmap cache and zero-duplication SAF URI support.
 */
class PdfDocumentEngine(private val context: Context) {

    private val maxMemoryKb = (Runtime.getRuntime().maxMemory() / 1024L).toInt()
    private val cacheSizeKb = (maxMemoryKb / 7).coerceIn(10 * 1024, 64 * 1024)

    private val bitmapCache = object : LruCache<String, Bitmap>(cacheSizeKb) {
        override fun sizeOf(key: String, value: Bitmap): Int {
            return value.allocationByteCount / 1024
        }
    }

    fun clearMemoryCache() {
        bitmapCache.evictAll()
    }

    suspend fun openDocument(file: File, password: String? = null): PdfOpenResult {
        return openDocumentSource(file = file, contentUri = null, password = password)
    }

    suspend fun openDocumentSource(
        file: File?,
        contentUri: Uri?,
        password: String? = null
    ): PdfOpenResult = withContext(Dispatchers.IO) {
        val useUri = contentUri != null && (file == null || !file.exists())
        if (useUri) {
            val uri = contentUri!!
            if (!FileUtils.isUriReadable(context, uri)) {
                return@withContext PdfOpenResult.Failure(PdfError.FileNotFound())
            }
            if (!FileUtils.isValidPdfUri(context, uri)) {
                return@withContext PdfOpenResult.Failure(PdfError.InvalidFormat())
            }
        } else {
            val target = file ?: return@withContext PdfOpenResult.Failure(PdfError.FileNotFound())
            if (!target.exists()) return@withContext PdfOpenResult.Failure(PdfError.FileNotFound())
            if (!target.canRead()) return@withContext PdfOpenResult.Failure(PdfError.AccessDenied())
            if (!FileUtils.isValidPdfFile(target)) return@withContext PdfOpenResult.Failure(PdfError.InvalidFormat())
        }

        val prefix = if (useUri) {
            "uri_${contentUri.toString().hashCode()}"
        } else {
            "${file!!.absolutePath}_${file.lastModified()}"
        }

        // Fast path: native Android PdfRenderer (works directly with File OR SAF ParcelFileDescriptor!)
        if (password.isNullOrEmpty()) {
            var pfd: ParcelFileDescriptor? = null
            var nativeRenderer: PdfRenderer? = null
            try {
                pfd = if (useUri) {
                    context.contentResolver.openFileDescriptor(contentUri!!, "r")
                        ?: return@withContext PdfOpenResult.Failure(PdfError.AccessDenied())
                } else {
                    ParcelFileDescriptor.open(file!!, ParcelFileDescriptor.MODE_READ_ONLY)
                }
                nativeRenderer = PdfRenderer(pfd)
                val count = nativeRenderer.pageCount
                if (count <= 0) {
                    nativeRenderer.close()
                    pfd.close()
                    return@withContext PdfOpenResult.Failure(PdfError.EmptyPdf())
                }
                return@withContext PdfOpenResult.Success(
                    PdfSession(
                        file = file?.takeIf { it.exists() },
                        contentUri = contentUri,
                        cacheKeyPrefix = prefix,
                        pageCount = count,
                        isPasswordProtected = false,
                        password = null,
                        nativeRenderer = nativeRenderer,
                        pfd = pfd,
                        pdfBoxDoc = null,
                        cache = bitmapCache
                    )
                )
            } catch (sec: SecurityException) {
                runCatching { nativeRenderer?.close() }
                runCatching { pfd?.close() }
                AppLogger.i("PdfDocumentEngine", "PDF requires password or permission")
                return@withContext PdfOpenResult.Failure(PdfError.PasswordRequired(sec))
            } catch (ce: kotlinx.coroutines.CancellationException) {
                runCatching { nativeRenderer?.close() }
                runCatching { pfd?.close() }
                throw ce
            } catch (e: Throwable) {
                runCatching { nativeRenderer?.close() }
                runCatching { pfd?.close() }
                AppLogger.w("PdfDocumentEngine", "Native PdfRenderer failed, falling back to PDFBox", e)
            }
        }

        // Fallback / Password-protected path via PDFBox-Android
        try {
            val doc = loadPdDocument(file, contentUri, password)
            val count = doc.numberOfPages
            if (count <= 0) {
                doc.close()
                return@withContext PdfOpenResult.Failure(PdfError.EmptyPdf())
            }
            PdfOpenResult.Success(
                PdfSession(
                    file = file?.takeIf { it.exists() },
                    contentUri = contentUri,
                    cacheKeyPrefix = prefix,
                    pageCount = count,
                    isPasswordProtected = doc.isEncrypted,
                    password = password,
                    nativeRenderer = null,
                    pfd = null,
                    pdfBoxDoc = doc,
                    cache = bitmapCache
                )
            )
        } catch (inv: InvalidPasswordException) {
            val err = if (password.isNullOrEmpty()) PdfError.PasswordRequired(inv) else PdfError.IncorrectPassword(inv)
            PdfOpenResult.Failure(err)
        } catch (e: Throwable) {
            PdfOpenResult.Failure(e.toPdfError("Failed opening PDF"))
        }
    }

    /**
     * Backward-compatible helper returning Triple(pageCount, isProtected, thumbPath).
     */
    suspend fun inspectAndCreateThumbnail(file: File, docKey: String): Triple<Int, Boolean, String?> {
        val res = inspectPdfSource(file = file, contentUri = null, docKey = docKey)
        return Triple(res.pageCount, res.isPasswordProtected, res.thumbnailPath)
    }

    /**
     * Inspects a File or SAF Uri to extract page count, encryption flag, cover thumbnail,
     * embedded metadata (title, author, subject), and whether the PDF contains searchable text.
     */
    suspend fun inspectPdfSource(
        file: File?,
        contentUri: Uri?,
        docKey: String
    ): PdfInspectionResult = withContext(Dispatchers.IO) {
        var pageCount = 0
        var isProtected = false
        var thumbPath: String? = null
        var title: String? = null
        var author: String? = null
        var subject: String? = null
        var isSearchable: Boolean? = null

        val useUri = contentUri != null && (file == null || !file.exists())

        // 1. Render crisp cover thumbnail using fast native PdfRenderer
        var pfd: ParcelFileDescriptor? = null
        var renderer: PdfRenderer? = null
        try {
            pfd = if (useUri) {
                context.contentResolver.openFileDescriptor(contentUri!!, "r")
            } else if (file != null && file.exists()) {
                ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY)
            } else null

            if (pfd != null) {
                renderer = PdfRenderer(pfd)
                pageCount = renderer.pageCount
                if (pageCount > 0) {
                    renderer.openPage(0).use { page ->
                        val width = 360
                        val aspect = if (page.width > 0) page.height.toFloat() / page.width.toFloat() else 1.414f
                        val height = (width * aspect).toInt().coerceIn(220, 560)
                        val bmp = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
                        val canvas = Canvas(bmp)
                        canvas.drawColor(Color.WHITE)
                        page.render(bmp, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)

                        val thumbFile = File(FileUtils.thumbnailCacheDir(context), "thumb_${docKey}.jpg")
                        FileOutputStream(thumbFile).use { out ->
                            bmp.compress(Bitmap.CompressFormat.JPEG, 86, out)
                        }
                        bmp.recycle()
                        thumbPath = thumbFile.absolutePath
                    }
                }
            }
        } catch (sec: SecurityException) {
            isProtected = true
        } catch (ce: kotlinx.coroutines.CancellationException) {
            throw ce
        } catch (e: Throwable) {
            AppLogger.w("PdfDocumentEngine", "Native thumbnail inspection failed, will try PDFBox", e)
        } finally {
            runCatching { renderer?.close() }
            runCatching { pfd?.close() }
        }

        // 2. Extract embedded Title, Author, Subject & Searchable Text check via PDFBox
        if (!isProtected) {
            runCatching {
                loadPdDocument(file, contentUri, null).use { pd ->
                    if (pageCount <= 0) pageCount = pd.numberOfPages
                    isProtected = pd.isEncrypted
                    val info = pd.documentInformation
                    title = info?.title?.trim()?.takeIf { it.isNotBlank() }
                    author = info?.author?.trim()?.takeIf { it.isNotBlank() }
                    subject = info?.subject?.trim()?.takeIf { it.isNotBlank() }

                    // Sample up to first 3 pages to distinguish searchable text PDF vs scanned image PDF
                    if (pd.numberOfPages > 0) {
                        val stripper = PDFTextStripper().apply {
                            startPage = 1
                            endPage = minOf(3, pd.numberOfPages)
                        }
                        val sampleText = runCatching { stripper.getText(pd).trim() }.getOrDefault("")
                        isSearchable = sampleText.length >= 12
                    }

                    if (thumbPath == null && pd.numberOfPages > 0) {
                        val bmp = PdfBoxRenderer(pd).renderImage(0, 0.55f, ImageType.RGB)
                        val thumbFile = File(FileUtils.thumbnailCacheDir(context), "thumb_${docKey}.jpg")
                        FileOutputStream(thumbFile).use { out ->
                            bmp.compress(Bitmap.CompressFormat.JPEG, 86, out)
                        }
                        bmp.recycle()
                        thumbPath = thumbFile.absolutePath
                    }
                }
            }.onFailure { err ->
                if (err is InvalidPasswordException) isProtected = true
                AppLogger.w("PdfDocumentEngine", "PDFBox metadata inspection note", err)
            }
        }

        PdfInspectionResult(
            pageCount = pageCount,
            isPasswordProtected = isProtected,
            thumbnailPath = thumbPath,
            title = title,
            author = author,
            subject = subject,
            isTextSearchable = isSearchable
        )
    }

    /**
     * Reads full PDF metadata from a File or SAF content URI.
     */
    suspend fun readMetadata(
        file: File?,
        password: String? = null,
        contentUri: Uri? = null
    ): Result<PdfMetadata> = withContext(Dispatchers.IO) {
        try {
            loadPdDocument(file, contentUri, password).use { pd ->
                val info = pd.documentInformation
                val dateFmt = SimpleDateFormat("MMM d, yyyy HH:mm", Locale.getDefault())
                val created = info?.creationDate?.time?.let { dateFmt.format(it) } ?: "Unknown"
                val modified = info?.modificationDate?.time?.let { dateFmt.format(it) }
                    ?: file?.let { FileUtils.formatDateTime(it.lastModified()) } ?: "Unknown"
                val sizeBytes = file?.takeIf { it.exists() }?.length()
                    ?: contentUri?.let { FileUtils.queryFileSize(context, it) } ?: 0L

                val searchable = if (pd.numberOfPages > 0) {
                    val stripper = PDFTextStripper().apply {
                        startPage = 1
                        endPage = minOf(3, pd.numberOfPages)
                    }
                    runCatching { stripper.getText(pd).trim().length >= 12 }.getOrNull()
                } else null

                val fallbackTitle = file?.nameWithoutExtension
                    ?: contentUri?.let { FileUtils.cleanBookTitle(FileUtils.queryDisplayName(context, it)) }
                    ?: "Untitled Book"

                Result.success(
                    PdfMetadata(
                        title = info?.title?.takeIf { it.isNotBlank() } ?: fallbackTitle,
                        author = info?.author?.takeIf { it.isNotBlank() } ?: "Unknown Author",
                        subject = info?.subject ?: "",
                        keywords = info?.keywords ?: "",
                        creator = info?.creator?.takeIf { it.isNotBlank() } ?: "Unknown",
                        producer = info?.producer?.takeIf { it.isNotBlank() } ?: "Unknown",
                        pageCount = pd.numberOfPages,
                        pdfVersion = "PDF ${pd.version}",
                        fileSizeBytes = sizeBytes,
                        isEncrypted = pd.isEncrypted,
                        isTextSearchable = searchable,
                        creationDate = created,
                        modificationDate = modified
                    )
                )
            }
        } catch (e: Throwable) {
            Result.failure(e)
        }
    }

    /**
     * Extracts real Table of Contents / Document Outline entries from PDF bookmarks hierarchy.
     */
    suspend fun readDocumentOutline(
        file: File?,
        contentUri: Uri? = null,
        password: String? = null
    ): Result<List<PdfOutlineEntry>> = withContext(Dispatchers.IO) {
        try {
            loadPdDocument(file, contentUri, password).use { pd ->
                val outline = pd.documentCatalog?.documentOutline
                    ?: return@withContext Result.success(emptyList())
                val entries = mutableListOf<PdfOutlineEntry>()

                fun traverse(node: PDOutlineItem?, level: Int) {
                    var current = node
                    var guard = 0
                    while (current != null && guard < 400) {
                        guard++
                        val itemTitle = current.title?.trim().orEmpty()
                        val targetPageIndex = resolveOutlinePageIndex(pd, current)
                        if (itemTitle.isNotBlank() && targetPageIndex in 0 until pd.numberOfPages) {
                            entries.add(PdfOutlineEntry(title = itemTitle, pageIndex = targetPageIndex, level = level))
                        }
                        if (level < 3) {
                            traverse(current.firstChild, level + 1)
                        }
                        current = current.nextSibling
                    }
                }

                traverse(outline.firstChild, 0)
                Result.success(entries)
            }
        } catch (e: Throwable) {
            AppLogger.w("PdfDocumentEngine", "Outline extraction failed", e)
            Result.failure(e)
        }
    }

    private fun resolveOutlinePageIndex(pd: PDDocument, item: PDOutlineItem): Int {
        runCatching {
            val dest = item.destination
            if (dest is PDPageDestination) {
                val idx = dest.retrievePageNumber()
                if (idx >= 0) return idx
                dest.page?.let { p ->
                    val found = pd.pages.indexOf(p)
                    if (found >= 0) return found
                }
            }
            val action = item.action
            if (action is PDActionGoTo) {
                val actionDest = action.destination
                if (actionDest is PDPageDestination) {
                    val idx = actionDest.retrievePageNumber()
                    if (idx >= 0) return idx
                    actionDest.page?.let { p ->
                        val found = pd.pages.indexOf(p)
                        if (found >= 0) return found
                    }
                }
            }
            val destPage = item.findDestinationPage(pd)
            if (destPage != null) {
                val found = pd.pages.indexOf(destPage)
                if (found >= 0) return found
            }
        }
        return -1
    }

    internal fun loadPdDocument(file: File?, contentUri: Uri?, password: String?): PDDocument {
        val useUri = contentUri != null && (file == null || !file.exists())
        return if (useUri) {
            val stream = context.contentResolver.openInputStream(contentUri!!)
                ?: throw IllegalStateException("Unable to open PDF stream")
            stream.use { input ->
                if (password != null) PDDocument.load(input, password) else PDDocument.load(input)
            }
        } else {
            val f = file ?: throw IllegalStateException("PDF file missing")
            if (password != null) PDDocument.load(f, password) else PDDocument.load(f)
        }
    }
}
