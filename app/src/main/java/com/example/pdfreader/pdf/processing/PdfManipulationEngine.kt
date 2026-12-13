package com.example.pdfreader.pdf.processing

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.graphics.Matrix as AndroidMatrix
import android.net.Uri
import com.example.pdfreader.utils.AppLogger
import com.example.pdfreader.utils.FileUtils
import com.tom_roush.pdfbox.io.MemoryUsageSetting
import com.tom_roush.pdfbox.multipdf.PDFMergerUtility
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPage
import com.tom_roush.pdfbox.pdmodel.PDPageContentStream
import com.tom_roush.pdfbox.pdmodel.common.PDRectangle
import com.tom_roush.pdfbox.pdmodel.encryption.AccessPermission
import com.tom_roush.pdfbox.pdmodel.encryption.StandardProtectionPolicy
import com.tom_roush.pdfbox.pdmodel.font.PDType1Font
import com.tom_roush.pdfbox.pdmodel.graphics.image.JPEGFactory
import com.tom_roush.pdfbox.pdmodel.graphics.image.PDImageXObject
import com.tom_roush.pdfbox.pdmodel.graphics.state.PDExtendedGraphicsState
import com.tom_roush.pdfbox.rendering.ImageType
import com.tom_roush.pdfbox.rendering.PDFRenderer
import com.tom_roush.pdfbox.util.Matrix
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.util.Calendar
import kotlin.math.min

data class CompressionStats(
    val outputFile: File,
    val originalBytes: Long,
    val compressedBytes: Long
) {
    val savedPercent: Int
        get() = if (originalBytes <= 0L) 0 else (((originalBytes - compressedBytes) * 100L) / originalBytes).toInt().coerceAtLeast(0)
}

/**
 * Full-featured local PDF manipulation, conversion, compression, and security engine using PDFBox-Android.
 */
class PdfManipulationEngine {

    private fun saveToTemp(doc: PDDocument, target: File): File {
        val parent = target.parentFile ?: File(".")
        if (!parent.exists()) parent.mkdirs()
        val temp = File(parent, "${target.name}.${System.nanoTime()}.work.tmp")
        try {
            doc.save(temp)
            return temp
        } catch (e: Throwable) {
            if (temp.exists()) temp.delete()
            throw e
        }
    }

    private fun commitTempFile(temp: File, target: File) {
        try {
            if (target.exists()) target.delete()
            if (!temp.renameTo(target)) {
                temp.copyTo(target, overwrite = true)
                temp.delete()
            }
        } catch (e: Throwable) {
            if (temp.exists()) temp.delete()
            throw e
        }
    }

    suspend fun rotatePages(
        sourceFile: File,
        pageRotations: Map<Int, Int>,
        outputFile: File,
        password: String? = null
    ): Result<File> = withContext(Dispatchers.IO) {
        var tempFile: File? = null
        try {
            val doc = if (password != null) PDDocument.load(sourceFile, password) else PDDocument.load(sourceFile)
            doc.use { pd ->
                if (pd.isEncrypted) pd.isAllSecurityToBeRemoved = true
                for ((pageIndex, deltaDegrees) in pageRotations) {
                    currentCoroutineContext().ensureActive()
                    if (pageIndex in 0 until pd.numberOfPages) {
                        val page = pd.getPage(pageIndex)
                        val newRotation = ((page.rotation + deltaDegrees) % 360 + 360) % 360
                        page.rotation = newRotation
                    }
                }
                currentCoroutineContext().ensureActive()
                tempFile = saveToTemp(pd, outputFile)
            }
            commitTempFile(tempFile!!, outputFile)
            Result.success(outputFile)
        } catch (ce: CancellationException) {
            tempFile?.takeIf { it.exists() }?.delete()
            throw ce
        } catch (e: Throwable) {
            tempFile?.takeIf { it.exists() }?.delete()
            AppLogger.e("PdfManipulation", "Rotate failed", e)
            Result.failure(e)
        }
    }

    suspend fun deletePages(
        sourceFile: File,
        pagesToDelete: Set<Int>,
        outputFile: File,
        password: String? = null
    ): Result<File> = withContext(Dispatchers.IO) {
        var tempFile: File? = null
        try {
            val doc = if (password != null) PDDocument.load(sourceFile, password) else PDDocument.load(sourceFile)
            doc.use { pd ->
                if (pd.isEncrypted) pd.isAllSecurityToBeRemoved = true
                if (pagesToDelete.size >= pd.numberOfPages) {
                    return@withContext Result.failure(IllegalArgumentException("Cannot delete all pages from a PDF."))
                }
                for (index in pagesToDelete.sortedDescending()) {
                    currentCoroutineContext().ensureActive()
                    if (index in 0 until pd.numberOfPages) {
                        pd.removePage(index)
                    }
                }
                currentCoroutineContext().ensureActive()
                tempFile = saveToTemp(pd, outputFile)
            }
            commitTempFile(tempFile!!, outputFile)
            Result.success(outputFile)
        } catch (ce: CancellationException) {
            tempFile?.takeIf { it.exists() }?.delete()
            throw ce
        } catch (e: Throwable) {
            tempFile?.takeIf { it.exists() }?.delete()
            AppLogger.e("PdfManipulation", "Delete pages failed", e)
            Result.failure(e)
        }
    }

    /**
     * Reorders, duplicates, or extracts pages using an explicit list of source page indices.
     * Example: [0, 2, 1, 1] reorders and duplicates page 1.
     */
    suspend fun buildDocumentFromPagePlan(
        sourceFile: File,
        pageIndicesPlan: List<Int>,
        rotationsByPlanPosition: Map<Int, Int> = emptyMap(),
        outputFile: File,
        password: String? = null
    ): Result<File> = withContext(Dispatchers.IO) {
        if (pageIndicesPlan.isEmpty()) {
            return@withContext Result.failure(IllegalArgumentException("At least one page is required."))
        }
        var tempFile: File? = null
        try {
            val src = if (password != null) PDDocument.load(sourceFile, password) else PDDocument.load(sourceFile)
            src.use { sourceDoc ->
                PDDocument().use { outDoc ->
                    pageIndicesPlan.forEachIndexed { pos, srcIndex ->
                        currentCoroutineContext().ensureActive()
                        if (srcIndex in 0 until sourceDoc.numberOfPages) {
                            val imported = outDoc.importPage(sourceDoc.getPage(srcIndex))
                            val extraRot = rotationsByPlanPosition[pos] ?: 0
                            if (extraRot != 0) {
                                imported.rotation = ((imported.rotation + extraRot) % 360 + 360) % 360
                            }
                        }
                    }
                    if (outDoc.numberOfPages == 0) {
                        return@withContext Result.failure(IllegalArgumentException("No valid pages selected."))
                    }
                    currentCoroutineContext().ensureActive()
                    tempFile = saveToTemp(outDoc, outputFile)
                }
            }
            commitTempFile(tempFile!!, outputFile)
            Result.success(outputFile)
        } catch (ce: CancellationException) {
            tempFile?.takeIf { it.exists() }?.delete()
            throw ce
        } catch (e: Throwable) {
            tempFile?.takeIf { it.exists() }?.delete()
            AppLogger.e("PdfManipulation", "Build from page plan failed", e)
            Result.failure(e)
        }
    }

    suspend fun insertPagesFromAnotherPdf(
        baseFile: File,
        insertedFile: File,
        insertAtPosition: Int,
        outputFile: File,
        basePassword: String? = null
    ): Result<File> = withContext(Dispatchers.IO) {
        var tempFile: File? = null
        try {
            val baseDoc = if (basePassword != null) PDDocument.load(baseFile, basePassword) else PDDocument.load(baseFile)
            val insertDoc = PDDocument.load(insertedFile)
            baseDoc.use { base ->
                insertDoc.use { ins ->
                    PDDocument().use { out ->
                        val clampedPos = insertAtPosition.coerceIn(0, base.numberOfPages)
                        for (i in 0 until clampedPos) {
                            currentCoroutineContext().ensureActive()
                            out.importPage(base.getPage(i))
                        }
                        for (j in 0 until ins.numberOfPages) {
                            currentCoroutineContext().ensureActive()
                            out.importPage(ins.getPage(j))
                        }
                        for (i in clampedPos until base.numberOfPages) {
                            currentCoroutineContext().ensureActive()
                            out.importPage(base.getPage(i))
                        }
                        currentCoroutineContext().ensureActive()
                        tempFile = saveToTemp(out, outputFile)
                    }
                }
            }
            commitTempFile(tempFile!!, outputFile)
            Result.success(outputFile)
        } catch (ce: CancellationException) {
            tempFile?.takeIf { it.exists() }?.delete()
            throw ce
        } catch (e: Throwable) {
            tempFile?.takeIf { it.exists() }?.delete()
            AppLogger.e("PdfManipulation", "Insert pages failed", e)
            Result.failure(e)
        }
    }

    suspend fun mergePdfs(
        inputFiles: List<File>,
        outputFile: File
    ): Result<File> = withContext(Dispatchers.IO) {
        if (inputFiles.size < 2) {
            return@withContext Result.failure(IllegalArgumentException("Select at least 2 PDF files to merge."))
        }
        val tempFile = File(outputFile.parentFile ?: File("."), "${outputFile.name}.${System.nanoTime()}.merge.tmp")
        try {
            val merger = PDFMergerUtility()
            merger.destinationFileName = tempFile.absolutePath
            for (file in inputFiles) {
                currentCoroutineContext().ensureActive()
                if (!file.exists()) {
                    return@withContext Result.failure(IllegalArgumentException("Missing file: ${file.name}"))
                }
                merger.addSource(file)
            }
            merger.mergeDocuments(MemoryUsageSetting.setupTempFileOnly())
            commitTempFile(tempFile, outputFile)
            Result.success(outputFile)
        } catch (ce: CancellationException) {
            if (tempFile.exists()) tempFile.delete()
            throw ce
        } catch (e: Throwable) {
            if (tempFile.exists()) tempFile.delete()
            AppLogger.e("PdfManipulation", "Merge failed", e)
            Result.failure(e)
        }
    }

    /**
     * Splits a PDF into multiple documents according to 1-based page ranges (e.g., listOf(1..2, 3..5)).
     */
    suspend fun splitPdfByRanges(
        sourceFile: File,
        oneBasedRanges: List<IntRange>,
        outputDir: File,
        baseName: String,
        password: String? = null
    ): Result<List<File>> = withContext(Dispatchers.IO) {
        if (oneBasedRanges.isEmpty()) {
            return@withContext Result.failure(IllegalArgumentException("Specify at least one page range."))
        }
        try {
            val created = mutableListOf<File>()
            val src = if (password != null) PDDocument.load(sourceFile, password) else PDDocument.load(sourceFile)
            src.use { pd ->
                val maxPage = pd.numberOfPages
                oneBasedRanges.forEachIndexed { idx, range ->
                    currentCoroutineContext().ensureActive()
                    val start = range.first.coerceIn(1, maxPage)
                    val end = range.last.coerceIn(start, maxPage)
                    val outFile = FileUtils.uniqueFile(outputDir, "${baseName}_part${idx + 1}_p${start}-${end}.pdf")
                    var partTemp: File? = null
                    PDDocument().use { partDoc ->
                        for (p in (start - 1) until end) {
                            currentCoroutineContext().ensureActive()
                            partDoc.importPage(pd.getPage(p))
                        }
                        partTemp = saveToTemp(partDoc, outFile)
                    }
                    commitTempFile(partTemp!!, outFile)
                    created.add(outFile)
                }
            }
            Result.success(created)
        } catch (ce: CancellationException) {
            throw ce
        } catch (e: Throwable) {
            AppLogger.e("PdfManipulation", "Split failed", e)
            Result.failure(e)
        }
    }

    /**
     * Converts one or multiple images (URIs or Files) into a high-quality PDF document.
     */
    suspend fun imagesToPdf(
        context: Context,
        imageUris: List<Uri>,
        outputFile: File
    ): Result<File> = withContext(Dispatchers.IO) {
        if (imageUris.isEmpty()) {
            return@withContext Result.failure(IllegalArgumentException("Select at least one image."))
        }
                var tempFile: File? = null
                try {
                    PDDocument().use { doc ->
                        for (uri in imageUris) {
                            currentCoroutineContext().ensureActive()
                            val bmp = decodeScaledBitmap(context, uri, maxDim = 2000)
                                ?: throw IllegalArgumentException("Could not decode selected image.")
                            try {
                                val isLandscape = bmp.width > bmp.height
                                val pageRect = if (isLandscape) {
                                    PDRectangle(PDRectangle.A4.height, PDRectangle.A4.width)
                                } else {
                                    PDRectangle.A4
                                }
                                val page = PDPage(pageRect)
                                doc.addPage(page)

                                val margin = 24f
                                val availW = pageRect.width - margin * 2
                                val availH = pageRect.height - margin * 2
                                val scale = min(availW / bmp.width.toFloat(), availH / bmp.height.toFloat())
                                val drawW = bmp.width * scale
                                val drawH = bmp.height * scale
                                val x = (pageRect.width - drawW) / 2f
                                val y = (pageRect.height - drawH) / 2f

                                val pdImage = JPEGFactory.createFromImage(doc, bmp, 0.9f)
                                PDPageContentStream(doc, page).use { cs ->
                                    cs.drawImage(pdImage, x, y, drawW, drawH)
                                }
                            } finally {
                                bmp.recycle()
                            }
                        }
                        tempFile = saveToTemp(doc, outputFile)
                    }
                    commitTempFile(tempFile!!, outputFile)
                    Result.success(outputFile)
                } catch (ce: CancellationException) {
                    tempFile?.takeIf { it.exists() }?.delete()
                    throw ce
                } catch (e: Throwable) {
                    tempFile?.takeIf { it.exists() }?.delete()
                    AppLogger.e("PdfManipulation", "Images to PDF failed", e)
                    Result.failure(e)
                }
            }

    /**
     * Converts selected PDF pages to PNG or JPEG image files.
     */
    suspend fun pdfToImages(
        sourceFile: File,
        outputDir: File,
        pageIndices: List<Int>,
        asPng: Boolean = true,
        dpi: Float = 160f,
        password: String? = null,
        onProgress: (Float) -> Unit = {}
    ): Result<List<File>> = withContext(Dispatchers.IO) {
        try {
            if (!outputDir.exists()) outputDir.mkdirs()
            val outputs = mutableListOf<File>()
            val doc = if (password != null) PDDocument.load(sourceFile, password) else PDDocument.load(sourceFile)
            doc.use { pd ->
                val renderer = PDFRenderer(pd)
                val pages = if (pageIndices.isEmpty()) (0 until pd.numberOfPages).toList() else pageIndices.filter { it in 0 until pd.numberOfPages }
                val base = sourceFile.nameWithoutExtension
                pages.forEachIndexed { step, pageIndex ->
                    val bmp = renderer.renderImageWithDPI(pageIndex, dpi, ImageType.RGB)
                    try {
                        val ext = if (asPng) "png" else "jpg"
                        val outFile = FileUtils.uniqueFile(outputDir, "${base}_page_${pageIndex + 1}.$ext")
                        FileOutputStream(outFile).use { out ->
                            if (asPng) {
                                bmp.compress(Bitmap.CompressFormat.PNG, 100, out)
                            } else {
                                bmp.compress(Bitmap.CompressFormat.JPEG, 90, out)
                            }
                        }
                        outputs.add(outFile)
                    } finally {
                        bmp.recycle()
                    }
                    onProgress((step + 1).toFloat() / pages.size.coerceAtLeast(1))
                }
            }
            Result.success(outputs)
        } catch (e: Throwable) {
            AppLogger.e("PdfManipulation", "PDF to images failed", e)
            Result.failure(e)
        }
    }

    /**
     * Compresses a PDF by re-encoding embedded images at lower JPEG quality & resolution,
     * and enabling stream compression.
     */
    suspend fun compressPdf(
        sourceFile: File,
        outputFile: File,
        jpegQuality: Float = 0.55f,
        maxImageDim: Int = 1280,
        password: String? = null
    ): Result<CompressionStats> = withContext(Dispatchers.IO) {
        var tempFile: File? = null
        try {
            val origBytes = sourceFile.length()
            val doc = if (password != null) PDDocument.load(sourceFile, password) else PDDocument.load(sourceFile)
            doc.use { pd ->
                if (pd.isEncrypted) pd.isAllSecurityToBeRemoved = true
                for (page in pd.pages) {
                    currentCoroutineContext().ensureActive()
                    val resources = page.resources ?: continue
                    for (name in resources.xObjectNames) {
                        val xObj = runCatching { resources.getXObject(name) }.getOrNull()
                        if (xObj is PDImageXObject) {
                            val bmp = runCatching { xObj.image }.getOrNull() ?: continue
                            try {
                                val scaled = downscaleIfNeeded(bmp, maxImageDim)
                                val compressed = JPEGFactory.createFromImage(pd, scaled, jpegQuality.coerceIn(0.25f, 0.9f))
                                resources.put(name, compressed)
                                if (scaled !== bmp) scaled.recycle()
                            } catch (e: Exception) {
                                AppLogger.w("PdfManipulation", "Skipping uncompressible image resource", e)
                            } finally {
                                bmp.recycle()
                            }
                        }
                    }
                }
                currentCoroutineContext().ensureActive()
                tempFile = saveToTemp(pd, outputFile)
            }
            commitTempFile(tempFile!!, outputFile)
            Result.success(
                CompressionStats(
                    outputFile = outputFile,
                    originalBytes = origBytes,
                    compressedBytes = outputFile.length()
                )
            )
        } catch (ce: CancellationException) {
            tempFile?.takeIf { it.exists() }?.delete()
            throw ce
        } catch (e: Throwable) {
            tempFile?.takeIf { it.exists() }?.delete()
            AppLogger.e("PdfManipulation", "Compress failed", e)
            Result.failure(e)
        }
    }

    suspend fun addWatermark(
        sourceFile: File,
        watermarkText: String,
        opacity: Float = 0.25f,
        fontSize: Float = 44f,
        angleDegrees: Float = 45f,
        colorArgb: Int = 0xFF0D47A1.toInt(),
        outputFile: File,
        password: String? = null
    ): Result<File> = withContext(Dispatchers.IO) {
        val safeText = watermarkText.filter { it.code in 32..126 }.trim()
        if (safeText.isEmpty()) {
            return@withContext Result.failure(IllegalArgumentException("Enter watermark text."))
        }
        var tempFile: File? = null
        try {
            val doc = if (password != null) PDDocument.load(sourceFile, password) else PDDocument.load(sourceFile)
            doc.use { pd ->
                if (pd.isEncrypted) pd.isAllSecurityToBeRemoved = true
                val r = ((colorArgb ushr 16) and 0xFF) / 255f
                val g = ((colorArgb ushr 8) and 0xFF) / 255f
                val b = (colorArgb and 0xFF) / 255f
                val textWidth = PDType1Font.HELVETICA_BOLD.getStringWidth(safeText) / 1000f * fontSize

                for (page in pd.pages) {
                    currentCoroutineContext().ensureActive()
                    val box = page.cropBox ?: page.mediaBox
                    PDPageContentStream(pd, page, PDPageContentStream.AppendMode.APPEND, true, true).use { cs ->
                        cs.saveGraphicsState()
                        val gs = PDExtendedGraphicsState().apply {
                            nonStrokingAlphaConstant = opacity.coerceIn(0.08f, 0.7f)
                        }
                        cs.setGraphicsStateParameters(gs)
                        cs.setNonStrokingColor(r, g, b)
                        val cx = box.lowerLeftX + box.width / 2f
                        val cy = box.lowerLeftY + box.height / 2f
                        val m = Matrix.getTranslateInstance(cx, cy)
                        m.concatenate(Matrix.getRotateInstance(Math.toRadians(angleDegrees.toDouble()), 0f, 0f))
                        m.concatenate(Matrix.getTranslateInstance(-textWidth / 2f, -fontSize / 3f))
                        cs.beginText()
                        cs.setFont(PDType1Font.HELVETICA_BOLD, fontSize)
                        cs.setTextMatrix(m)
                        cs.showText(safeText)
                        cs.endText()
                        cs.restoreGraphicsState()
                    }
                }
                tempFile = saveToTemp(pd, outputFile)
            }
            commitTempFile(tempFile!!, outputFile)
            Result.success(outputFile)
        } catch (ce: CancellationException) {
            tempFile?.takeIf { it.exists() }?.delete()
            throw ce
        } catch (e: Throwable) {
            tempFile?.takeIf { it.exists() }?.delete()
            AppLogger.e("PdfManipulation", "Watermark failed", e)
            Result.failure(e)
        }
    }

    suspend fun addPasswordProtection(
        sourceFile: File,
        userPassword: String,
        ownerPassword: String = userPassword,
        outputFile: File
    ): Result<File> = withContext(Dispatchers.IO) {
        if (userPassword.length < 4) {
            return@withContext Result.failure(IllegalArgumentException("Password must be at least 4 characters."))
        }
        var tempFile: File? = null
        try {
            PDDocument.load(sourceFile).use { pd ->
                val accessPermission = AccessPermission().apply {
                    setCanPrint(true)
                    setCanExtractContent(true)
                }
                val policy = StandardProtectionPolicy(ownerPassword, userPassword, accessPermission).apply {
                    encryptionKeyLength = 128
                    permissions = accessPermission
                }
                pd.protect(policy)
                tempFile = saveToTemp(pd, outputFile)
            }
            commitTempFile(tempFile!!, outputFile)
            Result.success(outputFile)
        } catch (ce: CancellationException) {
            tempFile?.takeIf { it.exists() }?.delete()
            throw ce
        } catch (e: Throwable) {
            tempFile?.takeIf { it.exists() }?.delete()
            AppLogger.e("PdfManipulation", "Password encryption failed", e)
            Result.failure(e)
        }
    }

    /**
     * Removes password protection ONLY when the user supplies the valid authorized password.
     */
    suspend fun removePasswordProtection(
        sourceFile: File,
        authorizedPassword: String,
        outputFile: File
    ): Result<File> = withContext(Dispatchers.IO) {
        if (authorizedPassword.isEmpty()) {
            return@withContext Result.failure(IllegalArgumentException("Enter the current PDF password."))
        }
        var tempFile: File? = null
        try {
            PDDocument.load(sourceFile, authorizedPassword).use { pd ->
                pd.isAllSecurityToBeRemoved = true
                tempFile = saveToTemp(pd, outputFile)
            }
            commitTempFile(tempFile!!, outputFile)
            Result.success(outputFile)
        } catch (ce: CancellationException) {
            tempFile?.takeIf { it.exists() }?.delete()
            throw ce
        } catch (e: Throwable) {
            tempFile?.takeIf { it.exists() }?.delete()
            AppLogger.e("PdfManipulation", "Password removal failed", e)
            Result.failure(e)
        }
    }

    suspend fun updateMetadata(
        sourceFile: File,
        title: String,
        author: String,
        subject: String,
        keywords: String,
        outputFile: File,
        password: String? = null
    ): Result<File> = withContext(Dispatchers.IO) {
        var tempFile: File? = null
        try {
            val doc = if (password != null) PDDocument.load(sourceFile, password) else PDDocument.load(sourceFile)
            doc.use { pd ->
                if (pd.isEncrypted) pd.isAllSecurityToBeRemoved = true
                val info = pd.documentInformation
                info.title = title
                info.author = author
                info.subject = subject
                info.keywords = keywords
                info.modificationDate = Calendar.getInstance()
                pd.documentInformation = info
                tempFile = saveToTemp(pd, outputFile)
            }
            commitTempFile(tempFile!!, outputFile)
            Result.success(outputFile)
        } catch (ce: CancellationException) {
            tempFile?.takeIf { it.exists() }?.delete()
            throw ce
        } catch (e: Throwable) {
            tempFile?.takeIf { it.exists() }?.delete()
            AppLogger.e("PdfManipulation", "Update metadata failed", e)
            Result.failure(e)
        }
    }

    /**
     * Generates a genuine multi-page starter PDF manual so first-time users immediately have
     * a real PDF file to view, search, edit existing text, annotate, bookmark, split, and print.
     */
    suspend fun createWelcomeGuidePdf(outputFile: File): Result<File> = withContext(Dispatchers.IO) {
        var tempFile: File? = null
        try {
            PDDocument().use { doc ->
                val info = doc.documentInformation
                info.title = "PDF Zenith User Guide"
                info.author = "PDF Zenith"
                info.subject = "Quick start manual for reading, text editing, annotating, and managing PDFs"
                info.keywords = "PDF, Zenith, Text Editor, Annotations, Search, Tools, Offline"
                info.creator = "PDF Zenith Engine"
                info.creationDate = Calendar.getInstance()
                doc.documentInformation = info

                val pages = listOf(
                    Triple(
                        "PDF Zenith",
                        "Welcome to Your Private Offline PDF Workspace",
                        listOf(
                            "Thank you for using PDF Zenith. Every document operation in this application",
                            "runs locally on your device using Android's native PDF renderer and Apache PDFBox.",
                            "",
                            "Key Capabilities Included:",
                            "  * Smooth vertical, horizontal, single-page, and two-page spread reading.",
                            "  * Direct existing PDF text editing: select, rewrite, replace, or delete text.",
                            "  * Reading themes: Classic White, Warm Sepia, Night Dark, and High Contrast.",
                            "  * Full-text search with match highlighting, case sensitivity, and on-device OCR.",
                            "  * Genuine PDF annotations: pen, pencil, highlight, underline, sticky notes, shapes.",
                            "  * Complete PDF toolkit: merge, split, compress, rotate, watermark, and protect."
                        )
                    ),
                    Triple(
                        "Chapter 1: Smart Reading & Search",
                        "Navigate Long Documents Effortlessly",
                        listOf(
                            "Use the top toolbar inside the reader to search for any keyword such as",
                            "'annotation', 'privacy', or 'compression'. Matches are highlighted directly",
                            "on the page with instant previous/next jumping.",
                            "",
                            "Bookmarks & Reading Progress:",
                            "  * Tap the bookmark icon on any page to save named reading markers.",
                            "  * Your exact reading page and progress percentage are saved automatically.",
                            "  * Enable Auto-Scroll for hands-free reading with adjustable speed.",
                            "  * Tap the center of a page to enter distraction-free full-screen mode."
                        )
                    ),
                    Triple(
                        "Chapter 2: Real PDF Editing & Page Organization",
                        "Non-Destructive Editing Built for Reliability",
                        listOf(
                            "Switch to Edit Mode from the reader toolbar to mark up your documents:",
                            "  * Freehand Pen & Pencil with adjustable stroke widths and custom colors.",
                            "  * Translucent Highlighter, Underline, and Strikethrough tools.",
                            "  * Add Text boxes, Sticky Notes, Shapes, Signatures, Images, and Date Stamps.",
                            "  * Add automatic Page Numbers, Watermarks, or Crop page margins.",
                            "",
                            "Your original PDF is preserved by default via 'Save as New PDF'.",
                            "Use the Page Organizer to rotate, reorder, duplicate, delete, extract,",
                            "or insert pages from another PDF document."
                        )
                    ),
                    Triple(
                        "Chapter 3: PDF Tools & Privacy Guarantee",
                        "100% Local Processing & Zero Cloud Uploads",
                        listOf(
                            "Explore the Tools tab to transform and manage PDF documents offline:",
                            "  * Images to PDF: Combine multiple photos into a clean A4 PDF.",
                            "  * PDF to Images: Export individual pages as crisp PNG or JPEG files.",
                            "  * Merge & Split: Combine reports or extract custom page ranges.",
                            "  * Compress PDF: Reduce file size by optimizing embedded images.",
                            "  * Security: Encrypt PDFs with 128-bit password protection or remove",
                            "    passwords when you provide the authorized key.",
                            "",
                            "Privacy Notice: Your documents and passwords never leave your device."
                        )
                    )
                )

                pages.forEachIndexed { index, (kicker, heading, lines) ->
                    val page = PDPage(PDRectangle.A4)
                    doc.addPage(page)
                    val w = page.mediaBox.width
                    val h = page.mediaBox.height

                    PDPageContentStream(doc, page).use { cs ->
                        // Header Deep Blue accent band
                        cs.setNonStrokingColor(13f / 255f, 71f / 255f, 161f / 255f)
                        cs.addRect(0f, h - 110f, w, 110f)
                        cs.fill()

                        // Subtle Indigo accent strip
                        cs.setNonStrokingColor(57f / 255f, 73f / 255f, 171f / 255f)
                        cs.addRect(0f, h - 118f, w, 8f)
                        cs.fill()

                        // Kicker text
                        cs.beginText()
                        cs.setNonStrokingColor(187f / 255f, 222f / 255f, 251f / 255f)
                        cs.setFont(PDType1Font.HELVETICA_BOLD, 12f)
                        cs.newLineAtOffset(48f, h - 42f)
                        cs.showText(kicker)
                        cs.endText()

                        // Heading text
                        cs.beginText()
                        cs.setNonStrokingColor(1f, 1f, 1f)
                        cs.setFont(PDType1Font.HELVETICA_BOLD, 20f)
                        cs.newLineAtOffset(48f, h - 76f)
                        cs.showText(heading)
                        cs.endText()

                        // Body copy
                        var y = h - 165f
                        cs.setNonStrokingColor(30f / 255f, 36f / 255f, 48f / 255f)
                        for (line in lines) {
                            if (line.isNotEmpty()) {
                                val isSubHeading = line.endsWith(":")
                                cs.beginText()
                                cs.setFont(
                                    if (isSubHeading) PDType1Font.HELVETICA_BOLD else PDType1Font.HELVETICA,
                                    if (isSubHeading) 13f else 11.5f
                                )
                                cs.newLineAtOffset(48f, y)
                                cs.showText(line)
                                cs.endText()
                            }
                            y -= 22f
                        }

                        // Footer line and page number
                        cs.setStrokingColor(210f / 255f, 220f / 255f, 235f / 255f)
                        cs.setLineWidth(0.8f)
                        cs.moveTo(48f, 56f)
                        cs.lineTo(w - 48f, 56f)
                        cs.stroke()

                        cs.beginText()
                        cs.setNonStrokingColor(100f / 255f, 116f / 255f, 139f / 255f)
                        cs.setFont(PDType1Font.HELVETICA, 10f)
                        cs.newLineAtOffset(48f, 38f)
                        cs.showText("PDF Zenith - Local Offline Document Suite")
                        cs.endText()

                        val pageLabel = "Page ${index + 1} of ${pages.size}"
                        cs.beginText()
                        cs.setFont(PDType1Font.HELVETICA_BOLD, 10f)
                        cs.newLineAtOffset(w - 115f, 38f)
                        cs.showText(pageLabel)
                        cs.endText()
                    }
                }
                tempFile = saveToTemp(doc, outputFile)
            }
            commitTempFile(tempFile!!, outputFile)
            Result.success(outputFile)
        } catch (ce: CancellationException) {
            tempFile?.takeIf { it.exists() }?.delete()
            throw ce
        } catch (e: Throwable) {
            tempFile?.takeIf { it.exists() }?.delete()
            AppLogger.e("PdfManipulation", "Failed creating welcome guide PDF", e)
            Result.failure(e)
        }
    }

    /**
     * Creates a refined multi-chapter hardcover-styled starter PDF book ("The Art of Slow Reading")
     * with real PDF Document Outline (Table of Contents), author metadata, and serif typography
     * so BookFlow's 3D Page Flip, Classic Book Spread, TOC, Search, Bookmarks, and Notes work immediately.
     */
    suspend fun createBookFlowStarterBook(outputFile: File): Result<File> = withContext(Dispatchers.IO) {
        var tempFile: File? = null
        try {
            PDDocument().use { doc ->
                doc.documentInformation.title = "The Art of Slow Reading"
                doc.documentInformation.author = "BookFlow Editorial Press"
                doc.documentInformation.subject = "Digital Reading Craftsmanship & BookFlow Guide"
                doc.documentInformation.creator = "BookFlow Studio"
                doc.documentInformation.creationDate = Calendar.getInstance()

                val outline = com.tom_roush.pdfbox.pdmodel.interactive.documentnavigation.outline.PDDocumentOutline()
                doc.documentCatalog.documentOutline = outline

                data class ChapterPage(
                    val tocTitle: String?,
                    val chapterLabel: String,
                    val heading: String,
                    val paragraphs: List<String>,
                    val isCover: Boolean = false
                )

                val bookPages = listOf(
                    ChapterPage(
                        tocTitle = "Cover",
                        chapterLabel = "BOOKFLOW EDITION",
                        heading = "The Art of Slow Reading",
                        paragraphs = listOf(
                            "A Field Guide to Immersive Digital Books",
                            "Curated by BookFlow Editorial Press",
                            "Drag any page corner to experience tactile 3D page-turning,",
                            "or switch to Classic Two-Page Spread for an open-book layout."
                        ),
                        isCover = true
                    ),
                    ChapterPage(
                        tocTitle = "Chapter I: Quiet Focus",
                        chapterLabel = "CHAPTER I",
                        heading = "The Architecture of Quiet Focus",
                        paragraphs = listOf(
                            "A physical book makes a gentle promise: nothing inside its pages will interrupt you.",
                            "When paper meets ink, the eye relaxes into a steady rhythm of margins, typography,",
                            "and deliberate turns of the leaf.",
                            "",
                            "BookFlow was designed around that exact quietness. Whether you are reading classic",
                            "literature, technical monographs, or archival essays, your library opens directly",
                            "into the text without visual clutter.",
                            "",
                            "Try dragging slowly from the right edge of this page. Watch the paper lift, curve,",
                            "and cast a soft shadow across the sheet beneath before settling smoothly into place."
                        )
                    ),
                    ChapterPage(
                        tocTitle = "Chapter II: Reading Modes",
                        chapterLabel = "CHAPTER II",
                        heading = "Five Ways to Hold a Book",
                        paragraphs = listOf(
                            "Every reader and every document calls for its own posture:",
                            "",
                            "1. Realistic 3D Page Flip — Drag any edge or corner to curl the sheet like fine paper.",
                            "2. Classic Book Spread — Two facing pages divided by a shaded linen spine.",
                            "3. Single Page Focus — Clean, distraction-free full-frame page presentation.",
                            "4. Continuous Scroll — Seamless vertical flow for long research papers.",
                            "5. Horizontal Swipe — Crisp left-to-right or right-to-left page sliding.",
                            "",
                            "Tap the center of any page at any time to reveal or conceal your reading controls."
                        )
                    ),
                    ChapterPage(
                        tocTitle = "Chapter III: Paper & Light",
                        chapterLabel = "CHAPTER III",
                        heading = "Seven Curated Reading Themes",
                        paragraphs = listOf(
                            "Light changes from morning coffee to midnight study. BookFlow adapts with seven",
                            "carefully tuned reading atmospheres:",
                            "",
                            "Original PDF preserves exact archival ink and photographs. Warm Paper, Cream Paper,",
                            "and Sepia soften stark white backgrounds into comforting parchment hues.",
                            "",
                            "After dusk, Night Mode and Dark Mode calm screen glare, while High Contrast",
                            "sharpens legibility for low-vision clarity. Pair any theme with custom margins,",
                            "brightness control, and Keep Screen Awake."
                        )
                    ),
                    ChapterPage(
                        tocTitle = "Chapter IV: Marginalia & Notes",
                        chapterLabel = "CHAPTER IV",
                        heading = "The Tradition of Marginalia",
                        paragraphs = listOf(
                            "Great readers have always conversed with their books in the margins.",
                            "",
                            "Tap the Bookmark ribbon in the top bar to save your place immediately.",
                            "Open the Notes drawer to record reflections, excerpts, and page citations that",
                            "stay permanently linked to this book—even for read-only PDFs on your device.",
                            "",
                            "Use Highlight, Underline, and Freehand Ink tools to mark key passages.",
                            "Every highlight and note is stored safely on your device and survives app restarts."
                        )
                    ),
                    ChapterPage(
                        tocTitle = "Chapter V: Search & OCR",
                        chapterLabel = "CHAPTER V",
                        heading = "Finding Every Phrase",
                        paragraphs = listOf(
                            "Searchable PDFs allow instant full-text search across hundreds of pages with",
                            "precise on-page match highlights and contextual snippets.",
                            "",
                            "When you import a scanned archive or photographed book whose pages contain only",
                            "images, BookFlow clearly identifies it as a Scanned PDF and offers on-device OCR",
                            "so you can extract, copy, and search its text completely offline."
                        )
                    ),
                    ChapterPage(
                        tocTitle = "Chapter VI: Reading Rhythm",
                        chapterLabel = "CHAPTER VI",
                        heading = "Measuring a Lifelong Habit",
                        paragraphs = listOf(
                            "Small daily sessions build remarkable libraries of knowledge.",
                            "",
                            "BookFlow tracks your active foreground reading time—pausing automatically whenever",
                            "you leave the app so your statistics remain honest and meaningful.",
                            "",
                            "Visit the Statistics tab to view your daily pages, weekly reading cadence,",
                            "active streak, and completion progress across every book in your collection."
                        )
                    ),
                    ChapterPage(
                        tocTitle = "Colophon & Library Tips",
                        chapterLabel = "COLOPHON",
                        heading = "Your Private Library Awaits",
                        paragraphs = listOf(
                            "Tap Import PDF on the Home or Library tab to add books directly from your device",
                            "using Android Storage Access Framework without duplicating large files.",
                            "",
                            "Organize books into custom Collections, star your Favorites, and back up or",
                            "restore your reading metadata anytime from Settings.",
                            "",
                            "Set in Times Roman & Italic. Prepared locally by BookFlow."
                        )
                    )
                )

                val createdPages = mutableListOf<PDPage>()
                for ((index, spec) in bookPages.withIndex()) {
                    val page = PDPage(PDRectangle.A4)
                    doc.addPage(page)
                    createdPages.add(page)

                    if (spec.tocTitle != null) {
                        val dest = com.tom_roush.pdfbox.pdmodel.interactive.documentnavigation.destination.PDPageFitDestination()
                        dest.page = page
                        val item = com.tom_roush.pdfbox.pdmodel.interactive.documentnavigation.outline.PDOutlineItem()
                        item.title = spec.tocTitle
                        item.destination = dest
                        outline.addLast(item)
                    }

                    val w = page.mediaBox.width
                    val h = page.mediaBox.height
                    PDPageContentStream(doc, page).use { cs ->
                        if (spec.isCover) {
                            // Classic hardcover ivory & espresso cover page
                            cs.setNonStrokingColor(246f / 255f, 241f / 255f, 232f / 255f)
                            cs.addRect(0f, 0f, w, h)
                            cs.fill()

                            // Deep espresso spine band on left
                            cs.setNonStrokingColor(42f / 255f, 32f / 255f, 24f / 255f)
                            cs.addRect(0f, 0f, 34f, h)
                            cs.fill()

                            // Antique gold hairline border
                            cs.setStrokingColor(184f / 255f, 138f / 255f, 68f / 255f)
                            cs.setLineWidth(1.5f)
                            cs.addRect(64f, 64f, w - 104f, h - 128f)
                            cs.stroke()

                            cs.setLineWidth(0.6f)
                            cs.addRect(72f, 72f, w - 120f, h - 144f)
                            cs.stroke()

                            // Edition label
                            cs.beginText()
                            cs.setNonStrokingColor(140f / 255f, 107f / 255f, 50f / 255f)
                            cs.setFont(PDType1Font.HELVETICA_BOLD, 11f)
                            cs.newLineAtOffset(105f, h - 185f)
                            cs.showText(spec.chapterLabel)
                            cs.endText()

                            // Cover Title
                            cs.beginText()
                            cs.setNonStrokingColor(35f / 255f, 28f / 255f, 22f / 255f)
                            cs.setFont(PDType1Font.TIMES_BOLD, 34f)
                            cs.newLineAtOffset(105f, h - 255f)
                            cs.showText("The Art of")
                            cs.endText()

                            cs.beginText()
                            cs.setNonStrokingColor(122f / 255f, 75f / 255f, 42f / 255f)
                            cs.setFont(PDType1Font.TIMES_BOLD_ITALIC, 38f)
                            cs.newLineAtOffset(105f, h - 302f)
                            cs.showText("Slow Reading")
                            cs.endText()

                            // Gold rule
                            cs.setStrokingColor(184f / 255f, 138f / 255f, 68f / 255f)
                            cs.setLineWidth(1.2f)
                            cs.moveTo(105f, h - 332f)
                            cs.lineTo(245f, h - 332f)
                            cs.stroke()

                            // Subtitle & intro lines
                            var y = h - 375f
                            cs.setNonStrokingColor(68f / 255f, 56f / 255f, 46f / 255f)
                            spec.paragraphs.forEachIndexed { idx, line ->
                                cs.beginText()
                                cs.setFont(
                                    if (idx == 0) PDType1Font.TIMES_ITALIC else PDType1Font.TIMES_ROMAN,
                                    if (idx == 0) 15f else 12.5f
                                )
                                cs.newLineAtOffset(105f, y)
                                cs.showText(line)
                                cs.endText()
                                y -= if (idx == 1) 44f else 24f
                            }

                            // Publisher mark at bottom
                            cs.beginText()
                            cs.setNonStrokingColor(122f / 255f, 75f / 255f, 42f / 255f)
                            cs.setFont(PDType1Font.TIMES_BOLD, 12f)
                            cs.newLineAtOffset(105f, 118f)
                            cs.showText("BOOKFLOW  ·  DIGITAL LIBRARY EDITION")
                            cs.endText()
                        } else {
                            // Classic literary book page layout
                            cs.setNonStrokingColor(253f / 255f, 251f / 255f, 247f / 255f)
                            cs.addRect(0f, 0f, w, h)
                            cs.fill()

                            // Running header
                            cs.beginText()
                            cs.setNonStrokingColor(150f / 255f, 138f / 255f, 124f / 255f)
                            cs.setFont(PDType1Font.TIMES_ITALIC, 9.5f)
                            cs.newLineAtOffset(68f, h - 52f)
                            cs.showText("The Art of Slow Reading")
                            cs.endText()

                            // Chapter tag
                            cs.beginText()
                            cs.setNonStrokingColor(140f / 255f, 107f / 255f, 50f / 255f)
                            cs.setFont(PDType1Font.HELVETICA_BOLD, 10f)
                            cs.newLineAtOffset(68f, h - 108f)
                            cs.showText(spec.chapterLabel)
                            cs.endText()

                            // Chapter Heading
                            cs.beginText()
                            cs.setNonStrokingColor(35f / 255f, 28f / 255f, 22f / 255f)
                            cs.setFont(PDType1Font.TIMES_BOLD, 24f)
                            cs.newLineAtOffset(68f, h - 142f)
                            cs.showText(spec.heading)
                            cs.endText()

                            // Subtle antique gold divider
                            cs.setStrokingColor(197f / 255f, 154f / 255f, 75f / 255f)
                            cs.setLineWidth(1.0f)
                            cs.moveTo(68f, h - 158f)
                            cs.lineTo(148f, h - 158f)
                            cs.stroke()

                            // Body prose
                            var y = h - 196f
                            cs.setNonStrokingColor(44f / 255f, 38f / 255f, 33f / 255f)
                            for (line in spec.paragraphs) {
                                if (line.isNotEmpty()) {
                                    cs.beginText()
                                    cs.setFont(PDType1Font.TIMES_ROMAN, 13f)
                                    cs.newLineAtOffset(68f, y)
                                    cs.showText(line)
                                    cs.endText()
                                }
                                y -= 23f
                            }

                            // Elegant footer page folio
                            cs.setStrokingColor(225f / 255f, 216f / 255f, 200f / 255f)
                            cs.setLineWidth(0.6f)
                            cs.moveTo(68f, 62f)
                            cs.lineTo(w - 68f, 62f)
                            cs.stroke()

                            cs.beginText()
                            cs.setNonStrokingColor(130f / 255f, 118f / 255f, 104f / 255f)
                            cs.setFont(PDType1Font.TIMES_ROMAN, 10.5f)
                            cs.newLineAtOffset(w / 2f - 18f, 42f)
                            cs.showText("— ${index + 1} —")
                            cs.endText()
                        }
                    }
                }
                tempFile = saveToTemp(doc, outputFile)
            }
            commitTempFile(tempFile!!, outputFile)
            Result.success(outputFile)
        } catch (ce: CancellationException) {
            tempFile?.takeIf { it.exists() }?.delete()
            throw ce
        } catch (e: Throwable) {
            tempFile?.takeIf { it.exists() }?.delete()
            AppLogger.e("PdfManipulation", "Failed creating BookFlow starter book", e)
            Result.failure(e)
        }
    }

    private fun decodeScaledBitmap(context: Context, uri: Uri, maxDim: Int): Bitmap? {
        val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        context.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, opts) }
        val w = opts.outWidth
        val h = opts.outHeight
        if (w <= 0 || h <= 0) return null
        var sample = 1
        while (w / sample > maxDim || h / sample > maxDim) sample *= 2
        val decodeOpts = BitmapFactory.Options().apply {
            inSampleSize = sample
            inPreferredConfig = Bitmap.Config.ARGB_8888
        }
        return context.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, decodeOpts) }
    }

    private fun downscaleIfNeeded(bmp: Bitmap, maxDim: Int): Bitmap {
        val longest = maxOf(bmp.width, bmp.height)
        if (longest <= maxDim) return bmp
        val ratio = maxDim.toFloat() / longest.toFloat()
        val matrix = AndroidMatrix().apply { postScale(ratio, ratio) }
        return Bitmap.createBitmap(bmp, 0, 0, bmp.width, bmp.height, matrix, true)
    }

    companion object {
        /**
         * Parses user page range strings like "1-3, 5, 7-9" into validated 1-based IntRanges.
         */
        fun parsePageRanges(input: String, maxPage: Int): List<IntRange> {
            val result = mutableListOf<IntRange>()
            if (maxPage <= 0) return result
            val parts = input.split(',', ';').map { it.trim() }.filter { it.isNotEmpty() }
            for (part in parts) {
                if (part.contains('-')) {
                    val bounds = part.split('-').mapNotNull { it.trim().toIntOrNull() }
                    if (bounds.size == 2) {
                        val s = bounds[0].coerceIn(1, maxPage)
                        val e = bounds[1].coerceIn(s, maxPage)
                        result.add(s..e)
                    }
                } else {
                    part.toIntOrNull()?.let { single ->
                        val clamped = single.coerceIn(1, maxPage)
                        result.add(clamped..clamped)
                    }
                }
            }
            return result
        }
    }
}
