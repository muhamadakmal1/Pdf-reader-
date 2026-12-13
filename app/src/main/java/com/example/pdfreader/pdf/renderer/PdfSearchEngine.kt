package com.example.pdfreader.pdf.renderer

import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import com.example.pdfreader.domain.model.NormalizedRect
import com.example.pdfreader.domain.model.PageTextResult
import com.example.pdfreader.domain.model.SearchMatch
import com.example.pdfreader.utils.AppLogger
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.text.PDFTextStripper
import com.tom_roush.pdfbox.text.TextPosition
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import java.io.File
import kotlin.coroutines.resume

data class DocumentSearchResult(
    val query: String,
    val matches: List<SearchMatch>,
    val scannedPageIndices: List<Int>
)

/**
 * Full-text PDF search engine backed by PDFBox TextPosition extraction
 * (supporting both File and SAF Uri sources) with on-device ML Kit OCR fallback for scanned PDFs.
 */
class PdfSearchEngine {

    private class IndexedTextStripper(
        private val pageWidth: Float,
        private val pageHeight: Float
    ) : PDFTextStripper() {

        val textBuilder = StringBuilder()
        val charBoxes = mutableListOf<NormalizedRect?>()

        override fun writeString(text: String?, textPositions: MutableList<TextPosition>?) {
            if (text.isNullOrEmpty()) return
            val w = pageWidth.coerceAtLeast(1f)
            val h = pageHeight.coerceAtLeast(1f)
            for (i in text.indices) {
                textBuilder.append(text[i])
                val tp = textPositions?.getOrNull(i)
                if (tp != null) {
                    val left = (tp.xDirAdj / w).coerceIn(0f, 1f)
                    val right = ((tp.xDirAdj + tp.widthDirAdj) / w).coerceIn(0f, 1f)
                    val bottom = (tp.yDirAdj / h).coerceIn(0f, 1f)
                    val top = ((tp.yDirAdj - tp.heightDir.coerceAtLeast(8f)) / h).coerceIn(0f, 1f)
                    charBoxes.add(NormalizedRect(left, top, right, bottom))
                } else {
                    charBoxes.add(null)
                }
            }
            textBuilder.append(' ')
            charBoxes.add(null)
        }
    }

    suspend fun searchDocument(
        file: File,
        query: String,
        caseSensitive: Boolean,
        password: String? = null
    ): Result<DocumentSearchResult> = searchDocumentSource(
        context = null,
        file = file,
        contentUri = null,
        query = query,
        caseSensitive = caseSensitive,
        password = password
    )

    suspend fun searchDocumentSource(
        context: Context?,
        file: File?,
        contentUri: Uri?,
        query: String,
        caseSensitive: Boolean,
        password: String? = null
    ): Result<DocumentSearchResult> = withContext(Dispatchers.Default) {
        val trimmed = query.trim()
        if (trimmed.isEmpty()) {
            return@withContext Result.success(DocumentSearchResult(trimmed, emptyList(), emptyList()))
        }
        try {
            val doc = loadDocument(context, file, contentUri, password)
            doc.use { pd ->
                val matches = mutableListOf<SearchMatch>()
                val scannedPages = mutableListOf<Int>()
                var globalIndex = 0

                for (pageIndex in 0 until pd.numberOfPages) {
                    currentCoroutineContext().ensureActive()
                    val page = pd.getPage(pageIndex)
                    val box = page.cropBox ?: page.mediaBox
                    val stripper = IndexedTextStripper(box.width, box.height).apply {
                        startPage = pageIndex + 1
                        endPage = pageIndex + 1
                        sortByPosition = true
                    }
                    stripper.getText(pd)
                    val pageText = stripper.textBuilder.toString()

                    if (pageText.isBlank()) {
                        scannedPages.add(pageIndex)
                        continue
                    }

                    val haystack = if (caseSensitive) pageText else pageText.lowercase()
                    val needle = if (caseSensitive) trimmed else trimmed.lowercase()

                    var searchFrom = 0
                    while (searchFrom < haystack.length) {
                        val found = haystack.indexOf(needle, searchFrom)
                        if (found < 0) break

                        val snippetStart = (found - 28).coerceAtLeast(0)
                        val snippetEnd = (found + needle.length + 36).coerceAtMost(pageText.length)
                        val prefix = if (snippetStart > 0) "…" else ""
                        val suffix = if (snippetEnd < pageText.length) "…" else ""
                        val snippet = prefix + pageText.substring(snippetStart, snippetEnd).replace('\n', ' ').trim() + suffix

                        val matchRect = computeUnionRect(stripper.charBoxes, found, found + needle.length)

                        matches.add(
                            SearchMatch(
                                pageIndex = pageIndex,
                                matchIndexInDoc = globalIndex++,
                                snippet = snippet,
                                matchedText = pageText.substring(found, (found + needle.length).coerceAtMost(pageText.length)),
                                isFromOcr = false,
                                boundingBox = matchRect
                            )
                        )
                        searchFrom = found + needle.length.coerceAtLeast(1)
                    }
                }
                Result.success(DocumentSearchResult(trimmed, matches, scannedPages))
            }
        } catch (ce: CancellationException) {
            throw ce
        } catch (e: Throwable) {
            AppLogger.e("PdfSearchEngine", "Search failed", e)
            Result.failure(e)
        }
    }

    suspend fun extractPageText(
        file: File,
        pageIndex: Int,
        password: String? = null
    ): Result<PageTextResult> = extractPageTextSource(
        context = null,
        file = file,
        contentUri = null,
        pageIndex = pageIndex,
        password = password
    )

    suspend fun extractPageTextSource(
        context: Context?,
        file: File?,
        contentUri: Uri?,
        pageIndex: Int,
        password: String? = null
    ): Result<PageTextResult> = withContext(Dispatchers.IO) {
        try {
            val doc = loadDocument(context, file, contentUri, password)
            doc.use { pd ->
                if (pageIndex !in 0 until pd.numberOfPages) {
                    return@withContext Result.failure(IndexOutOfBoundsException("Page $pageIndex out of bounds"))
                }
                val stripper = PDFTextStripper().apply {
                    startPage = pageIndex + 1
                    endPage = pageIndex + 1
                    sortByPosition = true
                }
                val raw = stripper.getText(pd).trim()
                Result.success(
                    PageTextResult(
                        pageIndex = pageIndex,
                        text = raw,
                        isFromOcr = false,
                        isLikelyScanned = raw.isBlank()
                    )
                )
            }
        } catch (ce: CancellationException) {
            throw ce
        } catch (e: Throwable) {
            AppLogger.e("PdfSearchEngine", "Page text extraction failed on page $pageIndex", e)
            Result.failure(e)
        }
    }

    private fun loadDocument(context: Context?, file: File?, contentUri: Uri?, password: String?): PDDocument {
        val useUri = contentUri != null && (file == null || !file.exists()) && context != null
        return if (useUri) {
            val stream = context!!.contentResolver.openInputStream(contentUri!!)
                ?: throw IllegalStateException("Cannot open PDF stream")
            stream.use { input ->
                if (password != null) PDDocument.load(input, password) else PDDocument.load(input)
            }
        } else {
            val f = file ?: throw IllegalStateException("PDF file missing")
            if (password != null) PDDocument.load(f, password) else PDDocument.load(f)
        }
    }

    /**
     * Runs on-device ML Kit OCR on a rendered bitmap for scanned PDF pages.
     * Results are explicitly flagged with isFromOcr = true.
     */
    suspend fun recognizeTextWithOcr(
        bitmap: Bitmap,
        pageIndex: Int,
        query: String? = null,
        caseSensitive: Boolean = false
    ): Result<Pair<PageTextResult, List<SearchMatch>>> = withContext(Dispatchers.Default) {
        try {
            val inputImage = InputImage.fromBitmap(bitmap, 0)
            val recognizer = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
            val visionText = suspendCancellableCoroutine { cont ->
                recognizer.process(inputImage)
                    .addOnSuccessListener { result ->
                        if (cont.isActive) cont.resume(Result.success(result))
                    }
                    .addOnFailureListener { err ->
                        if (cont.isActive) cont.resume(Result.failure(err))
                    }
            }.getOrThrow()

            val fullText = visionText.text.trim()
            val matches = mutableListOf<SearchMatch>()
            val trimmedQuery = query?.trim().orEmpty()
            if (trimmedQuery.isNotEmpty() && fullText.isNotEmpty()) {
                val bmpW = bitmap.width.toFloat().coerceAtLeast(1f)
                val bmpH = bitmap.height.toFloat().coerceAtLeast(1f)
                val needle = if (caseSensitive) trimmedQuery else trimmedQuery.lowercase()
                var idx = 0
                for (block in visionText.textBlocks) {
                    for (line in block.lines) {
                        val lineText = line.text
                        val hay = if (caseSensitive) lineText else lineText.lowercase()
                        if (hay.contains(needle)) {
                            val box = line.boundingBox?.let { r ->
                                NormalizedRect(
                                    left = (r.left / bmpW).coerceIn(0f, 1f),
                                    top = (r.top / bmpH).coerceIn(0f, 1f),
                                    right = (r.right / bmpW).coerceIn(0f, 1f),
                                    bottom = (r.bottom / bmpH).coerceIn(0f, 1f)
                                )
                            }
                            matches.add(
                                SearchMatch(
                                    pageIndex = pageIndex,
                                    matchIndexInDoc = idx++,
                                    snippet = lineText,
                                    matchedText = trimmedQuery,
                                    isFromOcr = true,
                                    boundingBox = box
                                )
                            )
                        }
                    }
                }
            }
            Result.success(
                PageTextResult(
                    pageIndex = pageIndex,
                    text = fullText,
                    isFromOcr = true,
                    isLikelyScanned = false
                ) to matches
            )
        } catch (e: Throwable) {
            AppLogger.e("PdfSearchEngine", "On-device OCR failed on page $pageIndex", e)
            Result.failure(e)
        }
    }

    private fun computeUnionRect(
        boxes: List<NormalizedRect?>,
        start: Int,
        endExclusive: Int
    ): NormalizedRect? {
        var minL = Float.MAX_VALUE
        var minT = Float.MAX_VALUE
        var maxR = 0f
        var maxB = 0f
        var foundAny = false
        for (i in start until endExclusive.coerceAtMost(boxes.size)) {
            val b = boxes[i] ?: continue
            foundAny = true
            if (b.left < minL) minL = b.left
            if (b.top < minT) minT = b.top
            if (b.right > maxR) maxR = b.right
            if (b.bottom > maxB) maxB = b.bottom
        }
        if (!foundAny) return null
        return NormalizedRect(
            left = (minL - 0.005f).coerceIn(0f, 1f),
            top = (minT - 0.005f).coerceIn(0f, 1f),
            right = (maxR + 0.005f).coerceIn(0f, 1f),
            bottom = (maxB + 0.005f).coerceIn(0f, 1f)
        )
    }
}
