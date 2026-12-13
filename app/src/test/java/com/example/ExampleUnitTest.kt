package com.example

import com.example.pdfreader.pdf.processing.PdfManipulationEngine
import com.example.pdfreader.utils.AppLogger
import com.example.pdfreader.utils.FileUtils
import com.example.pdfreader.utils.PdfError
import com.example.pdfreader.utils.toPdfError
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.io.FileNotFoundException

class ExampleUnitTest {

    @Test
    fun `filename sanitization cleans unsafe characters and ensures pdf extension`() {
        assertEquals("Report_2026_Final.pdf", FileUtils.sanitizeFileName("Report/2026:Final"))
        assertEquals("Already.pdf", FileUtils.sanitizeFileName("Already.pdf"))
        assertTrue(FileUtils.sanitizeFileName("   ").endsWith(".pdf"))
    }

    @Test
    fun `file size formatting outputs readable units`() {
        assertEquals("0 B", FileUtils.formatFileSize(0))
        assertEquals("512 B", FileUtils.formatFileSize(512))
        assertEquals("1 KB", FileUtils.formatFileSize(1024))
        assertEquals("1.5 MB", FileUtils.formatFileSize(1536L * 1024L))
    }

    @Test
    fun `page range parser parses single pages and multi ranges accurately`() {
        val ranges = PdfManipulationEngine.parsePageRanges("1-2, 4, 6-10", maxPage = 8)
        assertEquals(listOf(1..2, 4..4, 6..8), ranges)
        assertTrue(PdfManipulationEngine.parsePageRanges("", maxPage = 5).isEmpty())
    }

    @Test
    fun `logger redacts sensitive passwords`() {
        AppLogger.clear()
        AppLogger.e("SecurityTest", "Unlock failed password=MySecret123 for doc")
        val logs = AppLogger.recentErrors()
        assertTrue(logs.isNotEmpty())
        assertFalse(logs.last().message.contains("MySecret123"))
        assertTrue(logs.last().message.contains("[REDACTED]"))
    }

    @Test
    fun `error mapper maps exceptions to structured PdfError`() {
        assertTrue(FileNotFoundException("missing").toPdfError() is PdfError.FileNotFound)
        assertTrue(SecurityException("denied").toPdfError() is PdfError.AccessDenied)
        assertTrue(OutOfMemoryError("oom").toPdfError() is PdfError.OutOfMemory)
    }

    @Test
    fun `pdf magic header validation rejects non-pdf files`() {
        val tmp = File.createTempFile("not_a_pdf", ".pdf")
        try {
            tmp.writeText("Hello plain text file")
            assertFalse(FileUtils.isValidPdfFile(tmp))
            tmp.writeText("%PDF-1.7\n1 0 obj\n<<>>\nendobj")
            assertTrue(FileUtils.isValidPdfFile(tmp))
        } finally {
            tmp.delete()
        }
    }
}
