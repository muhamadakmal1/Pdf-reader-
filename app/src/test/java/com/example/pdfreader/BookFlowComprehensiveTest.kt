package com.example.pdfreader

import android.content.Context
import android.net.Uri
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.pdfreader.data.database.PdfReaderDatabase
import com.example.pdfreader.data.database.entity.FolderEntity
import com.example.pdfreader.data.database.entity.PdfDocumentEntity
import com.example.pdfreader.data.repository.PdfLibraryRepository
import com.example.pdfreader.data.repository.UserPreferencesRepository
import com.example.pdfreader.domain.model.EditorToolType
import com.example.pdfreader.domain.model.NormalizedPoint
import com.example.pdfreader.domain.model.PageLayoutMode
import com.example.pdfreader.domain.model.PageTurnSpeed
import com.example.pdfreader.domain.model.PdfAnnotationOp
import com.example.pdfreader.domain.model.ReadingDirection
import com.example.pdfreader.domain.model.ReadingTheme
import com.example.pdfreader.domain.model.ThemeMode
import com.example.pdfreader.domain.model.ZoomPreset
import com.example.pdfreader.pdf.processing.PdfManipulationEngine
import com.example.pdfreader.pdf.renderer.PdfDocumentEngine
import com.example.pdfreader.pdf.renderer.PdfSearchEngine
import com.example.pdfreader.utils.FileUtils
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPage
import com.tom_roush.pdfbox.pdmodel.PDPageContentStream
import com.tom_roush.pdfbox.pdmodel.common.PDRectangle
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.nio.file.Files
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale

/**
 * Comprehensive Robolectric & JVM verification suite for BookFlow PDF Book Reader.
 * Covers starter book creation, TOC outline extraction, searchable vs scanned PDF classification,
 * duplicate detection, missing file detection, notes/bookmarks/annotations persistence,
 * foreground-only reading analytics & streak calculation, DataStore preferences, and JSON backup/restore.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class BookFlowComprehensiveTest {

    private lateinit var context: Context
    private lateinit var workDir: File
    private lateinit var db: PdfReaderDatabase
    private lateinit var prefsRepo: UserPreferencesRepository
    private lateinit var docEngine: PdfDocumentEngine
    private lateinit var manipulationEngine: PdfManipulationEngine
    private lateinit var searchEngine: PdfSearchEngine
    private lateinit var libraryRepo: PdfLibraryRepository

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        workDir = Files.createTempDirectory("bookflow_test_").toFile()
        db = Room.inMemoryDatabaseBuilder(context, PdfReaderDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        prefsRepo = UserPreferencesRepository(context)
        docEngine = PdfDocumentEngine(context)
        manipulationEngine = PdfManipulationEngine()
        searchEngine = PdfSearchEngine()
        libraryRepo = PdfLibraryRepository(
            context = context,
            db = db,
            documentEngine = docEngine,
            manipulationEngine = manipulationEngine,
            prefsRepository = prefsRepo
        )
    }

    @After
    fun tearDown() {
        db.close()
        docEngine.clearMemoryCache()
        workDir.deleteRecursively()
    }

    @Test
    fun `starter book generates valid multi-page pdf with real TOC outline, metadata, and searchable text`() = runTest {
        val starterFile = File(workDir, "The_Art_of_Slow_Reading.pdf")
        manipulationEngine.createBookFlowStarterBook(starterFile).getOrThrow()

        assertTrue("Starter PDF must exist", starterFile.exists())
        assertTrue("Starter PDF must have valid %PDF- magic header", FileUtils.isValidPdfFile(starterFile))

        val inspection = docEngine.inspectPdfSource(file = starterFile, contentUri = null, docKey = "starter_test")
        assertEquals(8, inspection.pageCount)
        assertFalse(inspection.isPasswordProtected)
        assertEquals("The Art of Slow Reading", inspection.title)
        assertEquals("BookFlow Editorial Press", inspection.author)
        assertEquals(true, inspection.isTextSearchable)

        val outline = docEngine.readDocumentOutline(file = starterFile, contentUri = null).getOrThrow()
        assertTrue("Starter book must include a Table of Contents outline", outline.size >= 5)
        assertEquals(0, outline.first().pageIndex)
        assertTrue(outline.any { it.title.contains("Chapter", ignoreCase = true) })

        // Verify real full-text search inside the generated starter book
        val searchRes = searchEngine.searchDocument(starterFile, "BookFlow", caseSensitive = false).getOrThrow()
        assertTrue("Expected real search matches inside starter book", searchRes.matches.isNotEmpty())
        assertTrue("Searchable PDF must not be flagged as scanned", searchRes.scannedPageIndices.isEmpty())
    }

    @Test
    fun `scanned image-only pdf is clearly distinguished from searchable text pdf`() = runTest {
        val scannedPdf = File(workDir, "scanned_only.pdf")
        PDDocument().use { doc ->
            val page = PDPage(PDRectangle.A4)
            doc.addPage(page)
            PDPageContentStream(doc, page).use { cs ->
                cs.setNonStrokingColor(0.2f, 0.2f, 0.2f)
                cs.addRect(50f, 50f, 400f, 600f)
                cs.fill()
            }
            doc.save(scannedPdf)
        }

        val inspection = docEngine.inspectPdfSource(file = scannedPdf, contentUri = null, docKey = "scanned_test")
        assertEquals(1, inspection.pageCount)
        assertEquals(false, inspection.isTextSearchable)

        val searchRes = searchEngine.searchDocument(scannedPdf, "anything", caseSensitive = false).getOrThrow()
        assertTrue("Image-only PDF should be flagged as likely scanned", searchRes.scannedPageIndices.contains(0))
        assertTrue(searchRes.matches.isEmpty())
    }

    @Test
    fun `duplicate content fingerprint and missing file detection work accurately`() = runTest {
        val bookA = File(workDir, "book_a.pdf")
        manipulationEngine.createBookFlowStarterBook(bookA).getOrThrow()

        val bookCopy = File(workDir, "book_a_duplicate.pdf")
        bookA.copyTo(bookCopy, overwrite = true)

        val fpA = FileUtils.computeFileFingerprint(bookA)
        val fpCopy = FileUtils.computeFileFingerprint(bookCopy)
        assertNotNull(fpA)
        assertEquals("Identical PDF content must yield identical fingerprint", fpA, fpCopy)

        val entity = PdfDocumentEntity(
            displayName = "Book A",
            author = "Editorial Press",
            filePath = bookA.absolutePath,
            fileSizeBytes = bookA.length(),
            pageCount = 8,
            contentFingerprint = fpA
        )
        val insertedId = db.pdfDocumentDao().insert(entity)
        val saved = db.pdfDocumentDao().getById(insertedId)!!
        assertTrue("Existing file must be accessible", libraryRepo.isDocumentAccessible(saved))

        // Delete backing file -> missing file detector must catch it
        assertTrue(bookA.delete())
        assertFalse("Deleted backing file must be reported inaccessible", libraryRepo.isDocumentAccessible(saved))
    }

    @Test
    fun `bookmarks, personal notes, and overlay annotations persist locally and survive reload`() = runTest {
        val docId = db.pdfDocumentDao().insert(
            PdfDocumentEntity(
                displayName = "Essays on Typography",
                author = "E. Gill",
                filePath = File(workDir, "typography.pdf").absolutePath,
                pageCount = 24
            )
        )

        // Toggle bookmark ON then verify
        val added = libraryRepo.toggleBookmark(docId, "Essays on Typography", pageIndex = 4, label = "Proportional Harmony")
        assertTrue(added)
        val bms = libraryRepo.observeBookmarks(docId).first()
        assertEquals(1, bms.size)
        assertEquals(4, bms.first().pageIndex)
        assertEquals("Proportional Harmony", bms.first().label)

        // Add & update personal note
        val note = libraryRepo.addOrUpdateNote(
            documentId = docId,
            documentName = "Essays on Typography",
            pageIndex = 4,
            content = "Warm ivory contrast eases extended evening reading.",
            excerpt = "Proportional margins...",
            colorArgb = 0xFFC59A4BL
        )
        assertTrue(note.id > 0L)
        val notes = libraryRepo.observeNotes(docId).first()
        assertEquals(1, notes.size)
        assertEquals("Warm ivory contrast eases extended evening reading.", notes.first().content)

        // Save overlay annotations (works even for read-only PDFs)
        val ops = listOf(
            PdfAnnotationOp(
                id = "hl_1",
                pageIndex = 4,
                toolType = EditorToolType.HIGHLIGHT,
                colorArgb = 0xFFE6B84CL,
                strokeWidth = 14f,
                alpha = 0.35f,
                points = listOf(NormalizedPoint(0.15f, 0.30f), NormalizedPoint(0.75f, 0.30f))
            ),
            PdfAnnotationOp(
                id = "ul_1",
                pageIndex = 4,
                toolType = EditorToolType.UNDERLINE,
                colorArgb = 0xFF7A4B2AL,
                strokeWidth = 3f,
                points = listOf(NormalizedPoint(0.15f, 0.36f), NormalizedPoint(0.65f, 0.36f))
            )
        )
        libraryRepo.saveDraftAnnotations(docId, ops)
        val reloaded = libraryRepo.loadDraftAnnotations(docId)
        assertEquals(2, reloaded.size)
        assertEquals(EditorToolType.HIGHLIGHT, reloaded[0].toolType)
        assertEquals(EditorToolType.UNDERLINE, reloaded[1].toolType)
    }

    @Test
    fun `foreground reading analytics calculates total books, completed, streak, and 7-day activity`() = runTest {
        val doc1Id = db.pdfDocumentDao().insert(
            PdfDocumentEntity(
                displayName = "Book One",
                filePath = "/tmp/book1.pdf",
                pageCount = 10,
                lastPageRead = 9,
                readingProgress = 1.0f,
                lastOpenedAt = System.currentTimeMillis()
            )
        )
        val doc2Id = db.pdfDocumentDao().insert(
            PdfDocumentEntity(
                displayName = "Book Two",
                filePath = "/tmp/book2.pdf",
                pageCount = 20,
                lastPageRead = 5,
                readingProgress = 0.3f,
                lastOpenedAt = System.currentTimeMillis()
            )
        )

        // Record foreground sessions for today and yesterday -> 2-day reading streak
        val fmt = SimpleDateFormat("yyyy-MM-dd", Locale.US)
        val cal = Calendar.getInstance()
        val todayKey = fmt.format(cal.time)
        cal.add(Calendar.DAY_OF_YEAR, -1)
        val yesterdayKey = fmt.format(cal.time)

        db.readingSessionDao().insert(
            com.example.pdfreader.data.database.entity.ReadingSessionEntity(
                documentId = doc1Id,
                dateKey = yesterdayKey,
                startedAt = System.currentTimeMillis() - 86_400_000L,
                durationSeconds = 900L,
                pagesRead = 10
            )
        )
        libraryRepo.recordReadingSession(documentId = doc2Id, durationSeconds = 600L, pagesRead = 6)

        val summary = libraryRepo.analyticsSummary.first()
        assertEquals(2, summary.totalBooks)
        assertEquals(1, summary.booksCompleted)
        assertEquals(1, summary.currentlyReading)
        assertEquals(6, summary.pagesReadToday)
        assertTrue("Expected total reading time >= 1500s", summary.totalReadingSeconds >= 1500L)
        assertEquals("Expected 2-day reading streak across yesterday and today", 2, summary.currentStreakDays)
        assertEquals(7, summary.weeklyActivity.size)
        assertEquals(todayKey, summary.weeklyActivity.last().dateKey)
        assertEquals(6, summary.weeklyActivity.last().pagesRead)
    }

    @Test
    fun `json metadata backup export and restore preserves collections, progress, bookmarks, and notes`() = runTest {
        val folderId = db.folderDao().insert(FolderEntity(name = "Philosophy", colorHex = 0xFF7A4B2AL))
        val bookPath = File(workDir, "meditations.pdf").absolutePath
        val docId = db.pdfDocumentDao().insert(
            PdfDocumentEntity(
                displayName = "Meditations",
                author = "Marcus Aurelius",
                filePath = bookPath,
                folderId = folderId,
                pageCount = 50,
                lastPageRead = 18,
                readingProgress = 0.38f,
                isFavorite = true,
                totalReadingSeconds = 1200L
            )
        )
        libraryRepo.toggleBookmark(docId, "Meditations", 18, "Book IV")
        libraryRepo.addOrUpdateNote(docId, "Meditations", 18, "The obstacle to action advances action.")

        val backupFile = File(workDir, "bookflow_backup.json")
        val backupUri = Uri.fromFile(backupFile)
        val exportedCount = libraryRepo.exportMetadataBackup(backupUri).getOrThrow()
        assertEquals(1, exportedCount)
        assertTrue(backupFile.exists() && backupFile.length() > 50L)

        // Reset metadata fields on the book and wipe bookmarks/notes, then restore from JSON backup
        db.bookmarkDao().deleteById(db.bookmarkDao().getAllOnce().first().id)
        db.noteDao().deleteById(db.noteDao().getAllOnce().first().id)
        db.pdfDocumentDao().updateReadingProgress(docId, page = 0, totalPages = 50, progress = 0f, openedAt = 0L, completedAt = null)
        db.pdfDocumentDao().setFavorite(docId, false)

        val restoreMsg = libraryRepo.restoreMetadataBackup(backupUri).getOrThrow()
        assertTrue(restoreMsg.contains("Restored 1 book"))

        val restoredDoc = db.pdfDocumentDao().getById(docId)!!
        assertEquals(18, restoredDoc.lastPageRead)
        assertTrue(restoredDoc.isFavorite)
        assertEquals(1, libraryRepo.observeBookmarks(docId).first().size)
        assertEquals(1, libraryRepo.observeNotes(docId).first().size)
    }

    @Test
    fun `user preferences persist all 5 reading modes, 7 themes, curl settings, and toolbar toggles`() = runTest {
        prefsRepo.setThemeMode(ThemeMode.DARK)
        prefsRepo.setDefaultPageLayout(PageLayoutMode.CLASSIC_BOOK)
        prefsRepo.setReadingTheme(ReadingTheme.SEPIA)
        prefsRepo.setReadingDirection(ReadingDirection.RTL)
        prefsRepo.setPageTurnSpeed(PageTurnSpeed.RELAXED)
        prefsRepo.setPageCurlIntensity(0.72f)
        prefsRepo.setDefaultZoom(ZoomPreset.FIT_PAGE)
        prefsRepo.setAutoHideToolbar(false)
        prefsRepo.setKeepScreenAwake(true)
        prefsRepo.setReadingMarginsDp(18f)
        prefsRepo.setPageSpacingDp(16f)

        val saved = prefsRepo.preferencesFlow.first()
        assertEquals(ThemeMode.DARK, saved.themeMode)
        assertEquals(PageLayoutMode.CLASSIC_BOOK, saved.defaultPageLayout)
        assertEquals(ReadingTheme.SEPIA, saved.readingTheme)
        assertEquals(ReadingDirection.RTL, saved.readingDirection)
        assertEquals(PageTurnSpeed.RELAXED, saved.pageTurnSpeed)
        assertEquals(0.72f, saved.pageCurlIntensity, 0.01f)
        assertEquals(ZoomPreset.FIT_PAGE, saved.defaultZoom)
        assertFalse(saved.autoHideToolbar)
        assertTrue(saved.keepScreenAwake)
        assertEquals(18f, saved.readingMarginsDp, 0.01f)
        assertEquals(16f, saved.pageSpacingDp, 0.01f)
        assertEquals(5, PageLayoutMode.entries.size)
        assertEquals(7, ReadingTheme.entries.size)
    }
}
