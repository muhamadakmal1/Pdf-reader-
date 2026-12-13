package com.example.pdfreader

import com.example.pdfreader.domain.model.EditorToolType
import com.example.pdfreader.domain.model.NormalizedPoint
import com.example.pdfreader.domain.model.PdfAnnotationOp
import com.example.pdfreader.pdf.annotation.PdfEditingEngine
import com.example.pdfreader.pdf.processing.PdfManipulationEngine
import com.example.pdfreader.utils.FileUtils
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPage
import com.tom_roush.pdfbox.pdmodel.PDPageContentStream
import com.tom_roush.pdfbox.pdmodel.common.PDRectangle
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.io.File
import java.nio.file.Files

/**
 * Pure JVM integration tests executing real PDFBox-Android PDF manipulation,
 * editing, page organization, merge, split, metadata, and 128-bit password encryption/decryption.
 */
class PdfEngineIntegrationTest {

    private lateinit var workDir: File
    private lateinit var editingEngine: PdfEditingEngine
    private lateinit var manipulationEngine: PdfManipulationEngine

    @Before
    fun setUp() {
        workDir = Files.createTempDirectory("pdf_engine_test_").toFile()
        editingEngine = PdfEditingEngine()
        manipulationEngine = PdfManipulationEngine()
    }

    @After
    fun tearDown() {
        workDir.deleteRecursively()
    }

    private fun createSampleMultiPagePdf(target: File, pageCount: Int = 4): File {
        PDDocument().use { doc ->
            doc.documentInformation.title = "Sample PDF"
            doc.documentInformation.author = "PDF Reader"
            repeat(pageCount) { idx ->
                val page = PDPage(PDRectangle.A4)
                doc.addPage(page)
                PDPageContentStream(doc, page).use { cs ->
                    cs.setNonStrokingColor(0.05f, 0.28f, 0.63f)
                    cs.addRect(40f, 700f - idx * 20f, 200f, 40f)
                    cs.fill()
                }
            }
            doc.save(target)
        }
        return target
    }

    @Test
    fun `update pdf metadata preserves pages and writes new properties`() = runTest {
        val pdfFile = createSampleMultiPagePdf(File(workDir, "meta_src.pdf"), 4)
        assertTrue(FileUtils.isValidPdfFile(pdfFile))

        val updatedMetaFile = File(workDir, "meta_out.pdf")
        manipulationEngine.updateMetadata(
            sourceFile = pdfFile,
            title = "Updated Manual",
            author = "QA Suite",
            subject = "Testing",
            keywords = "pdf,test",
            outputFile = updatedMetaFile
        ).getOrThrow()

        PDDocument.load(updatedMetaFile).use { pd ->
            assertEquals(4, pd.numberOfPages)
            assertEquals("Updated Manual", pd.documentInformation.title)
            assertEquals("QA Suite", pd.documentInformation.author)
            assertEquals("Testing", pd.documentInformation.subject)
            assertEquals("pdf,test", pd.documentInformation.keywords)
        }
    }

    @Test
    fun `apply real vector annotations, highlights, shapes, sticky notes, and crop non-destructively`() = runTest {
        val original = createSampleMultiPagePdf(File(workDir, "orig.pdf"), 4)
        val origSize = original.length()

        val edited = File(workDir, "edited.pdf")
        val ops = listOf(
            PdfAnnotationOp(
                id = "pen1",
                pageIndex = 0,
                toolType = EditorToolType.PEN,
                colorArgb = 0xFF0D47A1,
                strokeWidth = 3f,
                points = listOf(NormalizedPoint(0.1f, 0.2f), NormalizedPoint(0.5f, 0.3f))
            ),
            PdfAnnotationOp(
                id = "hl1",
                pageIndex = 0,
                toolType = EditorToolType.HIGHLIGHT,
                colorArgb = 0xFFFFEB3B,
                points = listOf(NormalizedPoint(0.1f, 0.4f), NormalizedPoint(0.7f, 0.4f))
            ),
            PdfAnnotationOp(
                id = "rect1",
                pageIndex = 0,
                toolType = EditorToolType.SHAPE_RECT,
                colorArgb = 0xFF3949AB,
                startX = 0.2f,
                startY = 0.5f,
                endX = 0.6f,
                endY = 0.7f
            ),
            PdfAnnotationOp(
                id = "circle1",
                pageIndex = 1,
                toolType = EditorToolType.SHAPE_CIRCLE,
                colorArgb = 0xFF1976D2,
                startX = 0.2f,
                startY = 0.2f,
                endX = 0.5f,
                endY = 0.5f
            ),
            PdfAnnotationOp(
                id = "arrow1",
                pageIndex = 1,
                toolType = EditorToolType.SHAPE_ARROW,
                colorArgb = 0xFFE53935,
                startX = 0.1f,
                startY = 0.1f,
                endX = 0.8f,
                endY = 0.8f
            ),
            PdfAnnotationOp(
                id = "note1",
                pageIndex = 0,
                toolType = EditorToolType.STICKY_NOTE,
                colorArgb = 0xFFFFCA28,
                startX = 0.7f,
                startY = 0.2f,
                text = "Follow up on section 2"
            ),
            PdfAnnotationOp(
                id = "crop1",
                pageIndex = 2,
                toolType = EditorToolType.CROP,
                colorArgb = 0xFF0D47A1,
                startX = 0.1f,
                startY = 0.1f,
                endX = 0.9f,
                endY = 0.9f
            )
        )

        val saveRes = editingEngine.applyEditsAndSave(original, edited, ops)
        assertTrue(saveRes.isSuccess)
        assertEquals(origSize, original.length())
        assertTrue(edited.exists() && edited.length() > origSize)

        PDDocument.load(edited).use { pd ->
            assertEquals(4, pd.numberOfPages)
            assertTrue(pd.getPage(0).annotations.isNotEmpty())
            // Page 2 cropBox was genuinely reduced from full A4 width
            assertTrue(pd.getPage(2).cropBox.width < PDRectangle.A4.width)
        }
    }

    @Test
    fun `rotate, reorder, duplicate, delete, split, merge, and insert pages accurately`() = runTest {
        val base = createSampleMultiPagePdf(File(workDir, "base.pdf"), 4)

        // Rotate page 0 by 90 degrees
        val rotated = File(workDir, "rotated.pdf")
        manipulationEngine.rotatePages(base, mapOf(0 to 90), rotated).getOrThrow()
        PDDocument.load(rotated).use { pd ->
            assertEquals(90, pd.getPage(0).rotation)
            assertEquals(0, pd.getPage(1).rotation)
        }

        // Reorder & duplicate via page plan: [2, 0, 0] -> 3 pages
        val planned = File(workDir, "planned.pdf")
        manipulationEngine.buildDocumentFromPagePlan(base, listOf(2, 0, 0), outputFile = planned).getOrThrow()
        PDDocument.load(planned).use { pd -> assertEquals(3, pd.numberOfPages) }

        // Delete 1 page from 4-page PDF -> 3 pages
        val deleted = File(workDir, "deleted.pdf")
        manipulationEngine.deletePages(base, setOf(1), deleted).getOrThrow()
        PDDocument.load(deleted).use { pd -> assertEquals(3, pd.numberOfPages) }

        // Attempting to delete all pages fails safely
        val deleteAllRes = manipulationEngine.deletePages(base, setOf(0, 1, 2, 3), File(workDir, "bad.pdf"))
        assertTrue(deleteAllRes.isFailure)

        // Split 4-page PDF into 2 ranges (1-2 and 3-4)
        val splitFiles = manipulationEngine.splitPdfByRanges(base, listOf(1..2, 3..4), workDir, "split").getOrThrow()
        assertEquals(2, splitFiles.size)
        PDDocument.load(splitFiles[0]).use { assertEquals(2, it.numberOfPages) }
        PDDocument.load(splitFiles[1]).use { assertEquals(2, it.numberOfPages) }

        // Merge split files back into 4-page PDF
        val merged = File(workDir, "merged.pdf")
        manipulationEngine.mergePdfs(splitFiles, merged).getOrThrow()
        PDDocument.load(merged).use { assertEquals(4, it.numberOfPages) }

        // Insert pages from another PDF (4 + 2 = 6 pages)
        val inserted = File(workDir, "inserted.pdf")
        manipulationEngine.insertPagesFromAnotherPdf(base, splitFiles[0], 2, inserted).getOrThrow()
        PDDocument.load(inserted).use { assertEquals(6, it.numberOfPages) }
    }

    @Test
    fun `password protection, wrong password error, and authorized password removal`() = runTest {
        val plain = createSampleMultiPagePdf(File(workDir, "plain.pdf"), 3)

        val encrypted = File(workDir, "encrypted.pdf")
        manipulationEngine.addPasswordProtection(plain, "pass1234", "pass1234", encrypted).getOrThrow()

        // Wrong password fails gracefully
        val wrongUnlock = manipulationEngine.removePasswordProtection(encrypted, "wrong_pwd", File(workDir, "bad.pdf"))
        assertTrue(wrongUnlock.isFailure)

        // Removing password with authorized password creates unencrypted copy
        val unlocked = File(workDir, "unlocked.pdf")
        manipulationEngine.removePasswordProtection(encrypted, "pass1234", unlocked).getOrThrow()
        PDDocument.load(unlocked).use { pd ->
            assertFalse(pd.isEncrypted)
            assertEquals(3, pd.numberOfPages)
        }
    }
}
