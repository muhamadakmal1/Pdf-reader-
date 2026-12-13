package com.example.pdfreader

import com.example.pdfreader.domain.model.NormalizedRect
import com.example.pdfreader.domain.model.PageEditabilityStatus
import com.example.pdfreader.domain.model.PdfFontFamilyChoice
import com.example.pdfreader.domain.model.PdfPointRect
import com.example.pdfreader.domain.model.PdfTextAlignment
import com.example.pdfreader.domain.model.PdfTextEditOp
import com.example.pdfreader.domain.model.PdfTextStyleChoice
import com.example.pdfreader.pdf.editing.PdfFontStreamProvider
import com.example.pdfreader.pdf.editing.PdfTextEditorEngine
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPage
import com.tom_roush.pdfbox.pdmodel.PDPageContentStream
import com.tom_roush.pdfbox.pdmodel.common.PDRectangle
import com.tom_roush.pdfbox.pdmodel.font.PDType0Font
import com.tom_roush.pdfbox.pdmodel.graphics.color.PDDeviceRGB
import com.tom_roush.pdfbox.pdmodel.graphics.image.PDImageXObject
import com.tom_roush.pdfbox.text.PDFTextStripper
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.File
import java.nio.file.Files
import java.util.UUID

/**
 * Comprehensive pure-JVM test suite for the genuine Existing PDF Text Editor engine.
 * Builds real PDFs with embedded TrueType fonts, rewrites their content streams, and
 * independently reopens every exported PDF to verify structural integrity and text changes.
 */
class PdfTextEditorEngineTest {

    private lateinit var workDir: File
    private lateinit var textEditorEngine: PdfTextEditorEngine

    private fun locateBundledFont(fileName: String): File {
        val candidates = listOf(
            File("src/main/res/font/$fileName"),
            File("app/src/main/res/font/$fileName")
        )
        return candidates.firstOrNull { it.exists() }
            ?: error("Bundled font $fileName not found from cwd=${File(".").absolutePath}")
    }

    @Before
    fun setUp() {
        workDir = Files.createTempDirectory("pdf_text_editor_test_").toFile()
        val fontProvider = PdfFontStreamProvider { choice ->
            val name = when (choice) {
                PdfFontFamilyChoice.SANS_UNICODE -> "inter.ttf"
                PdfFontFamilyChoice.DISPLAY_UNICODE -> "plus_jakarta_sans.ttf"
                PdfFontFamilyChoice.MONO_UNICODE, PdfFontFamilyChoice.COURIER -> "jetbrains_mono.ttf"
                PdfFontFamilyChoice.HELVETICA, PdfFontFamilyChoice.TIMES -> "inter.ttf"
            }
            locateBundledFont(name).inputStream()
        }
        textEditorEngine = PdfTextEditorEngine(fontProvider)
    }

    @After
    fun tearDown() {
        workDir.deleteRecursively()
    }

    private fun createTextPdf(
        target: File,
        pages: List<List<Triple<Float, Float, String>>>,
        drawBackgroundBanner: Boolean = false
    ): File {
        val fontFile = locateBundledFont("inter.ttf")
        PDDocument().use { doc ->
            val font = PDType0Font.load(doc, fontFile.inputStream(), true)
            for (pageLines in pages) {
                val page = PDPage(PDRectangle.A4)
                doc.addPage(page)
                PDPageContentStream(doc, page).use { cs ->
                    if (drawBackgroundBanner) {
                        cs.setNonStrokingColor(0.90f, 0.94f, 0.98f)
                        cs.addRect(40f, 740f, 515f, 45f)
                        cs.fill()
                    }
                    cs.setNonStrokingColor(0.08f, 0.10f, 0.14f)
                    for ((x, y, text) in pageLines) {
                        cs.beginText()
                        cs.setFont(font, 12f)
                        cs.newLineAtOffset(x, y)
                        cs.showText(text)
                        cs.endText()
                    }
                }
            }
            doc.save(target)
        }
        return target
    }

    private fun readFullPageText(file: File, pageIndex: Int): String {
        return PDDocument.load(file).use { pd ->
            PDFTextStripper().apply {
                startPage = pageIndex + 1
                endPage = pageIndex + 1
                sortByPosition = true
            }.getText(pd)
        }
    }

    @Test
    fun `simple pdf genuine text replacement removes old text, writes new text, and preserves original`() = runTest {
        val src = createTextPdf(
            File(workDir, "simple.pdf"),
            listOf(
                listOf(
                    Triple(60f, 750f, "Quarterly Draft Report"),
                    Triple(60f, 700f, "Original typo sentense needing correction."),
                    Triple(60f, 650f, "Unchanged footer summary line.")
                )
            )
        )
        val originalBytes = src.readBytes()

        val pageInfo = textEditorEngine.extractEditableTextBlocks(src, 0).getOrThrow()
        assertEquals(PageEditabilityStatus.EDITABLE_TEXT, pageInfo.status)
        assertTrue("Expected at least 3 blocks, found ${pageInfo.blocks.size}", pageInfo.blocks.size >= 3)

        val targetBlock = pageInfo.blocks.first { it.text.contains("sentense") }
        val editOp = PdfTextEditOp(
            id = UUID.randomUUID().toString(),
            blockId = targetBlock.id,
            pageIndex = 0,
            originalText = targetBlock.text,
            newText = "Corrected production sentence verified cleanly.",
            normalizedBox = targetBlock.normalizedBox,
            pdfRect = targetBlock.pdfRect,
            fontFamily = PdfFontFamilyChoice.SANS_UNICODE,
            fontStyle = PdfTextStyleChoice.REGULAR,
            fontSizePt = 12f,
            colorArgb = 0xFF0D47A1L
        )

        val dst = File(workDir, "simple_edited.pdf")
        val report = textEditorEngine.applyTextEditsAndVerify(src, dst, listOf(editOp)).getOrThrow()

        assertTrue(report.verifiedReopenedOk)
        assertTrue("Expected at least 1 removed PDF operator", report.removedOperatorCount >= 1)
        assertEquals(1, report.appliedEditsCount)

        // Original PDF must remain byte-for-byte untouched
        assertArrayEquals(originalBytes, src.readBytes())

        // Reopen exported PDF independently and confirm old text is genuinely gone and new text exists
        val exportedText = readFullPageText(dst, 0)
        assertFalse("Old text should have been removed from content stream", exportedText.contains("sentense"))
        assertTrue("Replacement text must exist in exported PDF", exportedText.contains("Corrected production sentence verified cleanly."))
        assertTrue("Untouched header must remain", exportedText.contains("Quarterly Draft Report"))
        assertTrue("Untouched footer must remain", exportedText.contains("Unchanged footer summary line."))
    }

    @Test
    fun `genuine deletion removes targeted text block while keeping sibling lines intact`() = runTest {
        val src = createTextPdf(
            File(workDir, "delete_test.pdf"),
            listOf(
                listOf(
                    Triple(60f, 750f, "Keep Header Alpha"),
                    Triple(60f, 700f, "Confidential Draft Waterline To Remove"),
                    Triple(60f, 650f, "Keep Conclusion Omega")
                )
            )
        )

        val info = textEditorEngine.extractEditableTextBlocks(src, 0).getOrThrow()
        val toDelete = info.blocks.first { it.text.contains("Confidential Draft") }

        val deleteOp = PdfTextEditOp(
            id = UUID.randomUUID().toString(),
            blockId = toDelete.id,
            pageIndex = 0,
            originalText = toDelete.text,
            newText = "",
            normalizedBox = toDelete.normalizedBox,
            pdfRect = toDelete.pdfRect,
            fontSizePt = toDelete.fontSizePt
        )

        val dst = File(workDir, "deleted_out.pdf")
        val report = textEditorEngine.applyTextEditsAndVerify(src, dst, listOf(deleteOp)).getOrThrow()

        assertTrue(report.verifiedReopenedOk)
        val exportedText = readFullPageText(dst, 0)
        assertFalse(exportedText.contains("Confidential Draft"))
        assertTrue(exportedText.contains("Keep Header Alpha"))
        assertTrue(exportedText.contains("Keep Conclusion Omega"))
    }

    @Test
    fun `insert additional text onto an existing pdf page preserves existing content`() = runTest {
        val src = createTextPdf(
            File(workDir, "insert_src.pdf"),
            listOf(listOf(Triple(60f, 740f, "Existing Invoice Header")))
        )

        val insertOp = PdfTextEditOp(
            id = UUID.randomUUID().toString(),
            blockId = "ins_1",
            pageIndex = 0,
            originalText = "",
            newText = "Approved by Finance Department on 2026-12-04",
            normalizedBox = NormalizedRect(0.10f, 0.20f, 0.85f, 0.25f),
            pdfRect = PdfPointRect(60f, 680f, 440f, 18f, 684f),
            fontFamily = PdfFontFamilyChoice.SANS_UNICODE,
            fontSizePt = 12f,
            isInsertion = true
        )

        val dst = File(workDir, "insert_out.pdf")
        val report = textEditorEngine.applyTextEditsAndVerify(src, dst, listOf(insertOp)).getOrThrow()
        assertTrue(report.verifiedReopenedOk)

        val exportedText = readFullPageText(dst, 0)
        assertTrue(exportedText.contains("Existing Invoice Header"))
        assertTrue(exportedText.contains("Approved by Finance Department"))
    }

    @Test
    fun `multi-page pdf editing updates pages 1 and 3 while leaving page 2 untouched`() = runTest {
        val src = createTextPdf(
            File(workDir, "multipage.pdf"),
            listOf(
                listOf(Triple(60f, 750f, "Chapter One Draft Title")),
                listOf(Triple(60f, 750f, "Chapter Two Completely Untouched Content")),
                listOf(Triple(60f, 750f, "Chapter Three Legacy Summary"))
            )
        )

        val p0 = textEditorEngine.extractEditableTextBlocks(src, 0).getOrThrow().blocks.first()
        val p2 = textEditorEngine.extractEditableTextBlocks(src, 2).getOrThrow().blocks.first()

        val edits = listOf(
            PdfTextEditOp(
                id = "e1",
                blockId = p0.id,
                pageIndex = 0,
                originalText = p0.text,
                newText = "Chapter One Finalized Title",
                normalizedBox = p0.normalizedBox,
                pdfRect = p0.pdfRect,
                fontSizePt = 13f
            ),
            PdfTextEditOp(
                id = "e2",
                blockId = p2.id,
                pageIndex = 2,
                originalText = p2.text,
                newText = "Chapter Three Updated Executive Summary",
                normalizedBox = p2.normalizedBox,
                pdfRect = p2.pdfRect,
                fontSizePt = 12f
            )
        )

        val dst = File(workDir, "multipage_out.pdf")
        val report = textEditorEngine.applyTextEditsAndVerify(src, dst, edits).getOrThrow()
        assertTrue(report.verifiedReopenedOk)
        assertEquals(2, report.appliedEditsCount)

        PDDocument.load(dst).use { assertEquals(3, it.numberOfPages) }
        assertTrue(readFullPageText(dst, 0).contains("Chapter One Finalized Title"))
        assertFalse(readFullPageText(dst, 0).contains("Draft Title"))
        assertTrue(readFullPageText(dst, 1).contains("Chapter Two Completely Untouched Content"))
        assertTrue(readFullPageText(dst, 2).contains("Chapter Three Updated Executive Summary"))
        assertFalse(readFullPageText(dst, 2).contains("Legacy Summary"))
    }

    @Test
    fun `two-column layout edits left column cleanly without disturbing right column`() = runTest {
        val src = createTextPdf(
            File(workDir, "two_col.pdf"),
            pages = listOf(
                listOf(
                    Triple(50f, 700f, "Left Column Old Metric"),
                    Triple(340f, 700f, "Right Column Preserved Value")
                )
            ),
            drawBackgroundBanner = true
        )

        val info = textEditorEngine.extractEditableTextBlocks(src, 0).getOrThrow()
        assertTrue("Two columns should split into >=2 blocks, got ${info.blocks.size}", info.blocks.size >= 2)

        val leftBlock = info.blocks.first { it.text.contains("Left Column") }
        val op = PdfTextEditOp(
            id = "col_edit",
            blockId = leftBlock.id,
            pageIndex = 0,
            originalText = leftBlock.text,
            newText = "Left Column Revised Metric",
            normalizedBox = leftBlock.normalizedBox,
            pdfRect = leftBlock.pdfRect,
            fontSizePt = 12f
        )

        val dst = File(workDir, "two_col_out.pdf")
        val report = textEditorEngine.applyTextEditsAndVerify(src, dst, listOf(op)).getOrThrow()
        assertTrue(report.verifiedReopenedOk)

        val exported = readFullPageText(dst, 0)
        assertTrue(exported.contains("Left Column Revised Metric"))
        assertFalse(exported.contains("Old Metric"))
        assertTrue("Right column must remain intact", exported.contains("Right Column Preserved Value"))
    }

    @Test
    fun `multilingual and unicode text editing embeds TrueType glyphs cleanly`() = runTest {
        val src = createTextPdf(
            File(workDir, "unicode_src.pdf"),
            listOf(listOf(Triple(60f, 720f, "Replace me with multilingual Unicode text")))
        )
        val block = textEditorEngine.extractEditableTextBlocks(src, 0).getOrThrow().blocks.first()
        val multilingual = "Café résumé naïve · über mañana · €120 £45 · 🚀"

        val op = PdfTextEditOp(
            id = "uni_1",
            blockId = block.id,
            pageIndex = 0,
            originalText = block.text,
            newText = multilingual,
            normalizedBox = block.normalizedBox,
            pdfRect = block.pdfRect,
            fontFamily = PdfFontFamilyChoice.SANS_UNICODE,
            fontSizePt = 12f
        )

        val dst = File(workDir, "unicode_out.pdf")
        val report = textEditorEngine.applyTextEditsAndVerify(src, dst, listOf(op)).getOrThrow()
        assertTrue(report.verifiedReopenedOk)

        val exported = readFullPageText(dst, 0)
        assertTrue("Expected accented French in output: $exported", exported.contains("Café résumé naïve"))
        assertTrue("Expected German/Spanish accents in output: $exported", exported.contains("über mañana"))
        assertTrue("Expected Euro and Pound symbols in output: $exported", exported.contains("€120 £45"))
        // Unsupported color emoji must not crash PDF writer and must produce an honest diagnostic warning
        assertTrue(
            "Expected honest warning for unsupported emoji glyph, warnings=${report.warnings}",
            report.warnings.any { it.contains("unsupported glyphs", ignoreCase = true) }
        )
    }

    @Test
    fun `scanned image-only pdf is detected as SCANNED_NEEDS_OCR and supports OCR replacement edit`() = runTest {
        val scannedPdf = File(workDir, "scanned.pdf")
        PDDocument().use { doc ->
            val page = PDPage(PDRectangle.A4)
            doc.addPage(page)
            val rawRgbPixel = byteArrayOf(240.toByte(), 240.toByte(), 240.toByte())
            val img = PDImageXObject(doc, ByteArrayInputStream(rawRgbPixel), null, 1, 1, 8, PDDeviceRGB.INSTANCE)
            PDPageContentStream(doc, page).use { cs ->
                cs.drawImage(img, 0f, 0f, PDRectangle.A4.width, PDRectangle.A4.height)
            }
            doc.save(scannedPdf)
        }

        val info = textEditorEngine.extractEditableTextBlocks(scannedPdf, 0).getOrThrow()
        assertEquals(PageEditabilityStatus.SCANNED_NEEDS_OCR, info.status)
        assertTrue(info.blocks.isEmpty())

        // Apply an OCR-flagged replacement edit (as produced by ML Kit OCR on device)
        val ocrEdit = PdfTextEditOp(
            id = "ocr_edit_1",
            blockId = "ocr_p0_b0",
            pageIndex = 0,
            originalText = "Scanned Invoice #102",
            newText = "Corrected Invoice #103",
            normalizedBox = NormalizedRect(0.10f, 0.15f, 0.60f, 0.20f),
            pdfRect = PdfPointRect(60f, 660f, 300f, 24f, 665f),
            fontFamily = PdfFontFamilyChoice.SANS_UNICODE,
            fontSizePt = 14f,
            isFromOcr = true
        )

        val dst = File(workDir, "scanned_edited.pdf")
        val report = textEditorEngine.applyTextEditsAndVerify(scannedPdf, dst, listOf(ocrEdit)).getOrThrow()
        assertTrue(report.verifiedReopenedOk)
        assertTrue(readFullPageText(dst, 0).contains("Corrected Invoice #103"))
    }

    @Test
    fun `long paragraph rewrite wraps across multiple lines with custom alignment and styling`() = runTest {
        val src = createTextPdf(
            File(workDir, "wrap_src.pdf"),
            listOf(listOf(Triple(60f, 700f, "Short line")))
        )
        val block = textEditorEngine.extractEditableTextBlocks(src, 0).getOrThrow().blocks.first()
        val longParagraph = "This is a substantially rewritten multi-sentence paragraph designed to verify automatic word wrapping, font sizing, center alignment, and clean reflow inside PDF Zenith without clipping."

        val op = PdfTextEditOp(
            id = "wrap_1",
            blockId = block.id,
            pageIndex = 0,
            originalText = block.text,
            newText = longParagraph,
            normalizedBox = block.normalizedBox,
            pdfRect = block.pdfRect.copy(width = 360f),
            fontFamily = PdfFontFamilyChoice.DISPLAY_UNICODE,
            fontStyle = PdfTextStyleChoice.BOLD,
            fontSizePt = 11f,
            colorArgb = 0xFF1B5E20L,
            alignment = PdfTextAlignment.CENTER,
            wrapWidthRatio = 1.0f
        )

        val dst = File(workDir, "wrap_out.pdf")
        val report = textEditorEngine.applyTextEditsAndVerify(src, dst, listOf(op)).getOrThrow()
        assertTrue(report.verifiedReopenedOk)

        val exported = readFullPageText(dst, 0)
        val wrappedLines = exported.trim().lines().filter { it.isNotBlank() }
        val normalized = exported.replace(Regex("\\s+"), " ")
        assertFalse(normalized.contains("Short line"))
        assertTrue("Expected paragraph to wrap across >= 2 lines, got ${wrappedLines.size}", wrappedLines.size >= 2)
        assertTrue(normalized.contains("substantially rewritten"))
        assertTrue(normalized.contains("clean reflow inside PDF Zenith without clipping."))
    }
}
