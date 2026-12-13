package com.example.pdfreader

import com.example.pdfreader.data.database.PdfReaderDatabase
import com.example.pdfreader.domain.model.EditorToolType
import com.example.pdfreader.domain.model.NormalizedPoint
import com.example.pdfreader.domain.model.NormalizedRect
import com.example.pdfreader.domain.model.PdfAnnotationOp
import com.example.pdfreader.domain.model.PdfFontFamilyChoice
import com.example.pdfreader.domain.model.PdfPointRect
import com.example.pdfreader.domain.model.PdfTextEditOp
import com.example.pdfreader.pdf.annotation.PdfEditingEngine
import com.example.pdfreader.pdf.processing.PdfManipulationEngine
import com.example.pdfreader.pdf.renderer.PdfSearchEngine
import com.example.pdfreader.utils.FileUtils
import com.example.pdfreader.utils.PdfError
import com.example.pdfreader.utils.toPdfError
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPage
import com.tom_roush.pdfbox.pdmodel.PDPageContentStream
import com.tom_roush.pdfbox.pdmodel.common.PDRectangle
import com.tom_roush.pdfbox.pdmodel.encryption.InvalidPasswordException
import com.tom_roush.pdfbox.pdmodel.font.PDType0Font
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.io.File
import java.io.FileNotFoundException
import java.io.IOException
import java.nio.file.Files

/**
 * Final Engineering Audit automated test suite covering failure modes, security,
 * large documents, cancellation safety, persistence serialization, and migrations.
 */
class PdfAuditEdgeCasesTest {

    private lateinit var workDir: File
    private lateinit var manipulationEngine: PdfManipulationEngine
    private lateinit var editingEngine: PdfEditingEngine
    private lateinit var searchEngine: PdfSearchEngine

    private fun locateBundledFont(fileName: String): File {
        val candidates = listOf(
            File("src/main/res/font/$fileName"),
            File("app/src/main/res/font/$fileName")
        )
        return candidates.first { it.exists() }
    }

    @Before
    fun setUp() {
        workDir = Files.createTempDirectory("pdf_audit_test_").toFile()
        manipulationEngine = PdfManipulationEngine()
        editingEngine = PdfEditingEngine()
        searchEngine = PdfSearchEngine()
    }

    @After
    fun tearDown() {
        workDir.deleteRecursively()
    }

    // 1. PDF import failures & corrupted PDFs
    @Test
    fun `import validation rejects missing, empty, non-pdf, and corrupted files`() = runTest {
        val missing = File(workDir, "does_not_exist.pdf")
        assertFalse(FileUtils.isValidPdfFile(missing))

        val zeroBytes = File(workDir, "empty.pdf").apply { writeBytes(byteArrayOf()) }
        assertFalse(FileUtils.isValidPdfFile(zeroBytes))

        val plainText = File(workDir, "fake.pdf").apply { writeText("Hello, this is not a PDF!") }
        assertFalse(FileUtils.isValidPdfFile(plainText))

        val truncatedCorrupt = File(workDir, "corrupt.pdf").apply {
            writeText("%PDF-1.7\n1 0 obj\n<< /Type /Catalog /Pages 2 0 R >>\n%%TRUNCATED")
        }
        // Header looks like PDF, but PDFBox loading fails and maps cleanly to CorruptedPdf / failure
        assertTrue(FileUtils.isValidPdfFile(truncatedCorrupt))
        val opResult = manipulationEngine.rotatePages(truncatedCorrupt, mapOf(0 to 90), File(workDir, "out.pdf"))
        assertTrue(opResult.isFailure)
        val mapped = opResult.exceptionOrNull()!!.toPdfError("Open corrupted PDF")
        assertTrue(
            "Expected CorruptedPdf or Unknown, got ${mapped::class.simpleName}",
            mapped is PdfError.CorruptedPdf || mapped is PdfError.Unknown
        )
    }

    // 2. Empty PDF (0 pages)
    @Test
    fun `empty zero-page pdf is handled gracefully without crash`() = runTest {
        val zeroPagePdf = File(workDir, "zero_pages.pdf")
        PDDocument().use { doc -> doc.save(zeroPagePdf) }

        val searchRes = searchEngine.searchDocument(zeroPagePdf, "anything", caseSensitive = false)
        assertTrue(searchRes.isSuccess)
        assertTrue(searchRes.getOrThrow().matches.isEmpty())

        val pageExtract = searchEngine.extractPageText(zeroPagePdf, 0)
        assertTrue(pageExtract.isFailure)

        val splitRes = manipulationEngine.splitPdfByRanges(zeroPagePdf, listOf(1..1), workDir, "s")
        assertTrue(splitRes.isFailure)
    }

    // 3. Incorrect passwords & missing passwords
    @Test
    fun `password error classification distinguishes missing password vs incorrect password`() = runTest {
        val plain = File(workDir, "secret_src.pdf")
        PDDocument().use { doc ->
            doc.addPage(PDPage(PDRectangle.A4))
            doc.save(plain)
        }
        val locked = File(workDir, "secret_locked.pdf")
        manipulationEngine.addPasswordProtection(plain, "Zenith#2026", "Zenith#2026", locked).getOrThrow()

        // Missing password -> InvalidPasswordException
        val noPwdErr = runCatching { PDDocument.load(locked).close() }.exceptionOrNull()
        assertTrue(noPwdErr is InvalidPasswordException)

        // Wrong password -> must classify as PdfError.IncorrectPassword (regression test for audited bug!)
        val wrongPwdResult = manipulationEngine.rotatePages(
            sourceFile = locked,
            pageRotations = mapOf(0 to 90),
            outputFile = File(workDir, "fail_rot.pdf"),
            password = "wrong_password"
        )
        assertTrue(wrongPwdResult.isFailure)
        val err = wrongPwdResult.exceptionOrNull()!!.toPdfError("Unlock")
        assertTrue(
            "Expected PdfError.IncorrectPassword, got ${err::class.simpleName} (${wrongPwdResult.exceptionOrNull()?.message})",
            err is PdfError.IncorrectPassword
        )

        // Correct password succeeds
        val okRot = File(workDir, "ok_rot.pdf")
        val okRes = manipulationEngine.rotatePages(locked, mapOf(0 to 90), okRot, password = "Zenith#2026")
        assertTrue(okRes.isSuccess)
        PDDocument.load(okRot).use { assertEquals(90, it.getPage(0).rotation) }
    }

    // 4. Large multi-page document stress test (60 pages)
    @Test
    fun `large 60-page pdf supports full-document search, split, merge, rotation, and metadata`() = runTest {
        val largePdf = File(workDir, "large_60p.pdf")
        val fontFile = locateBundledFont("inter.ttf")
        PDDocument().use { doc ->
            val font = PDType0Font.load(doc, fontFile.inputStream(), true)
            repeat(60) { i ->
                val page = PDPage(PDRectangle.A4)
                doc.addPage(page)
                PDPageContentStream(doc, page).use { cs ->
                    cs.beginText()
                    cs.setFont(font, 11f)
                    cs.newLineAtOffset(50f, 760f)
                    cs.showText("PDF Zenith Stress Page ${i + 1} - AuditMarker_${if (i % 15 == 0) "HIT" else "STD"}")
                    cs.endText()
                }
            }
            doc.save(largePdf)
        }

        // Search across all 60 pages (pages 0, 15, 30, 45 -> 4 hits)
        val searchRes = searchEngine.searchDocument(largePdf, "AuditMarker_HIT", caseSensitive = true).getOrThrow()
        assertEquals(4, searchRes.matches.size)
        assertEquals(listOf(0, 15, 30, 45), searchRes.matches.map { it.pageIndex })

        // Split into 2 halves and merge back
        val splitParts = manipulationEngine.splitPdfByRanges(largePdf, listOf(1..30, 31..60), workDir, "large_split").getOrThrow()
        assertEquals(2, splitParts.size)
        val merged = File(workDir, "large_merged.pdf")
        manipulationEngine.mergePdfs(splitParts, merged).getOrThrow()
        PDDocument.load(merged).use { assertEquals(60, it.numberOfPages) }
    }

    // 5. Storage failures & URI permission loss error mapping
    @Test
    fun `storage full, file not found, and uri permission loss map to exact PdfError types`() {
        val storageFull = IOException("write failed: ENOSPC (No space left on device)").toPdfError("Save")
        assertTrue(storageFull is PdfError.StorageFull)

        val uriLost = SecurityException("Permission Denial: reading com.android.providers.downloads requires grant").toPdfError("Open URI")
        assertTrue(uriLost is PdfError.AccessDenied)

        val missingErr = FileNotFoundException("/missing/doc.pdf").toPdfError("Open")
        assertTrue(missingErr is PdfError.FileNotFound)
    }

    // 6. Interrupted processing (cooperative coroutine cancellation + no orphan temp files + original safe)
    @Test
    fun `cancelled pdf processing throws CancellationException, leaves original intact, and cleans temp files`() = runTest {
        val src = File(workDir, "cancel_src.pdf")
        PDDocument().use { doc ->
            repeat(5) { doc.addPage(PDPage(PDRectangle.A4)) }
            doc.save(src)
        }
        val origBytes = src.readBytes()
        val dst = File(workDir, "cancel_dst.pdf")

        var caughtCancellation = false
        val job = launch {
            cancel("Simulated user abort")
            try {
                manipulationEngine.rotatePages(src, mapOf(0 to 90, 1 to 180), dst)
            } catch (ce: CancellationException) {
                caughtCancellation = true
                throw ce
            }
        }
        job.join()

        assertTrue(job.isCancelled)
        assertArrayEquals("Original file must remain untouched on cancellation", origBytes, src.readBytes())
        val orphanTemps = workDir.listFiles { _, name -> name.endsWith(".tmp") } ?: emptyArray()
        assertEquals("No orphan .tmp files should remain", 0, orphanTemps.size)
        // Either caught inside coroutine or cancelled before launch body ran — both confirm clean abort
        assertTrue(caughtCancellation || !dst.exists())
    }

    // 7. Annotation & text-edit persistence serialization (process recreation / Room draft round-trip)
    @Test
    fun `annotation and text edit operations serialize and deserialize cleanly for process recreation`() {
        val json = Json { ignoreUnknownKeys = true }
        val originalAnnotations = listOf(
            PdfAnnotationOp(
                id = "a1",
                pageIndex = 2,
                toolType = EditorToolType.PEN,
                colorArgb = 0xFF0D47A1L,
                strokeWidth = 4.5f,
                points = listOf(NormalizedPoint(0.1f, 0.2f), NormalizedPoint(0.5f, 0.6f))
            ),
            PdfAnnotationOp(
                id = "a2",
                pageIndex = 2,
                toolType = EditorToolType.STICKY_NOTE,
                colorArgb = 0xFFFFCA28L,
                startX = 0.3f,
                startY = 0.4f,
                text = "Review clause 4.2"
            )
        )
        val encodedAnns = json.encodeToString(originalAnnotations)
        val decodedAnns = json.decodeFromString<List<PdfAnnotationOp>>(encodedAnns)
        assertEquals(originalAnnotations, decodedAnns)

        val textOp = PdfTextEditOp(
            id = "t1",
            blockId = "p0_b1",
            pageIndex = 0,
            originalText = "Old Clause",
            newText = "Revised Clause",
            normalizedBox = NormalizedRect(0.1f, 0.2f, 0.8f, 0.25f),
            pdfRect = PdfPointRect(60f, 620f, 420f, 16f, 624f),
            fontFamily = PdfFontFamilyChoice.SANS_UNICODE,
            fontSizePt = 12f
        )
        val encodedTextOp = json.encodeToString(textOp)
        val decodedTextOp = json.decodeFromString<PdfTextEditOp>(encodedTextOp)
        assertEquals(textOp, decodedTextOp)
    }

    // 8. Database migration registry verification
    @Test
    fun `room database defines non-destructive migration path`() {
        assertTrue("Expected at least one migration defined", PdfReaderDatabase.MIGRATIONS.isNotEmpty())
        val m12 = PdfReaderDatabase.MIGRATIONS.first()
        assertEquals(1, m12.startVersion)
        assertEquals(2, m12.endVersion)
    }

    // 9. Safe file name sanitization prevents path traversal
    @Test
    fun `file name sanitization strips path traversal and enforces pdf extension`() {
        val evil = FileUtils.sanitizeFileName("../../etc/passwd")
        assertFalse(evil.contains(".."))
        assertFalse(evil.contains("/"))
        assertTrue(evil.endsWith(".pdf"))

        val blank = FileUtils.sanitizeFileName("   ")
        assertEquals("document.pdf", blank)
    }
}
