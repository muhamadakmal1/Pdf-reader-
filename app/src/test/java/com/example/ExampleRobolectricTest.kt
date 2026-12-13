package com.example

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.pdfreader.data.database.PdfReaderDatabase
import com.example.pdfreader.data.database.entity.AnnotationEntity
import com.example.pdfreader.data.database.entity.BookmarkEntity
import com.example.pdfreader.data.database.entity.FolderEntity
import com.example.pdfreader.data.database.entity.PdfDocumentEntity
import com.example.pdfreader.data.database.entity.SearchHistoryEntity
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

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ExampleRobolectricTest {

    private lateinit var context: Context
    private lateinit var db: PdfReaderDatabase

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        db = Room.inMemoryDatabaseBuilder(context, PdfReaderDatabase::class.java)
            .allowMainThreadQueries()
            .build()
    }

    @After
    fun tearDown() {
        db.close()
    }

    @Test
    fun `app name string resource matches BookFlow`() {
        val appName = context.getString(R.string.app_name)
        assertEquals("BookFlow", appName)
    }

    @Test
    fun `room database persists documents, folders, favorites, progress, and soft delete`() = runTest {
        val folderId = db.folderDao().insert(FolderEntity(name = "Work Reports"))
        assertTrue(folderId > 0)

        val docId = db.pdfDocumentDao().insert(
            PdfDocumentEntity(
                displayName = "Quarterly.pdf",
                filePath = "/tmp/Quarterly.pdf",
                folderId = folderId,
                fileSizeBytes = 102400L,
                pageCount = 12
            )
        )
        assertTrue(docId > 0)

        // Toggle favorite
        db.pdfDocumentDao().setFavorite(docId, true)
        val favs = db.pdfDocumentDao().observeFavorites().first()
        assertEquals(1, favs.size)
        assertTrue(favs.first().isFavorite)

        // Update reading progress
        db.pdfDocumentDao().updateReadingProgress(docId, page = 5, totalPages = 12, progress = 0.5f, openedAt = 123456L, completedAt = null)
        val updated = db.pdfDocumentDao().getById(docId)
        assertNotNull(updated)
        assertEquals(5, updated!!.lastPageRead)
        assertEquals(0.5f, updated.readingProgress, 0.01f)

        // Soft delete moves to trash and excludes from active list
        db.pdfDocumentDao().softDelete(docId, System.currentTimeMillis())
        assertTrue(db.pdfDocumentDao().observeAllActive().first().isEmpty())
        assertEquals(1, db.pdfDocumentDao().observeTrash().first().size)

        // Restore brings document back
        db.pdfDocumentDao().restore(docId)
        assertEquals(1, db.pdfDocumentDao().observeAllActive().first().size)
        assertTrue(db.pdfDocumentDao().observeTrash().first().isEmpty())
    }

    @Test
    fun `room database persists bookmarks, annotations, and search history with cascade delete`() = runTest {
        val docId = db.pdfDocumentDao().insert(
            PdfDocumentEntity(displayName = "Manual.pdf", filePath = "/tmp/Manual.pdf", pageCount = 10)
        )

        db.bookmarkDao().upsert(BookmarkEntity(documentId = docId, pageIndex = 2, label = "Key Table"))
        val bookmarks = db.bookmarkDao().observeForDocument(docId).first()
        assertEquals(1, bookmarks.size)
        assertEquals("Key Table", bookmarks.first().label)

        db.annotationDao().upsertAll(
            listOf(
                AnnotationEntity(
                    id = "op-1",
                    documentId = docId,
                    pageIndex = 0,
                    toolType = "PEN",
                    payloadJson = "{}"
                )
            )
        )
        assertEquals(1, db.annotationDao().getForDocumentOnce(docId).size)

        db.searchHistoryDao().insert(SearchHistoryEntity(documentId = docId, query = "privacy"))
        assertEquals(1, db.searchHistoryDao().observeHistory(docId).first().size)

        // Hard delete cascades bookmarks & annotations
        db.pdfDocumentDao().hardDeleteById(docId)
        assertTrue(db.bookmarkDao().observeForDocument(docId).first().isEmpty())
        assertTrue(db.annotationDao().getForDocumentOnce(docId).isEmpty())

        db.searchHistoryDao().clearAll()
        assertFalse(db.searchHistoryDao().observeAllHistory().first().isNotEmpty())
    }
}
