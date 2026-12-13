package com.example.pdfreader.data.repository

import android.content.Context
import android.content.Intent
import android.net.Uri
import com.example.pdfreader.data.database.PdfReaderDatabase
import com.example.pdfreader.data.database.entity.ActivityLogEntity
import com.example.pdfreader.data.database.entity.AnnotationEntity
import com.example.pdfreader.data.database.entity.BookmarkEntity
import com.example.pdfreader.data.database.entity.FolderEntity
import com.example.pdfreader.data.database.entity.NoteEntity
import com.example.pdfreader.data.database.entity.PdfDocumentEntity
import com.example.pdfreader.data.database.entity.ReadingSessionEntity
import com.example.pdfreader.data.database.entity.SearchHistoryEntity
import com.example.pdfreader.domain.model.ActivityType
import com.example.pdfreader.domain.model.BackupAnnotation
import com.example.pdfreader.domain.model.BackupBook
import com.example.pdfreader.domain.model.BackupBookmark
import com.example.pdfreader.domain.model.BackupCollection
import com.example.pdfreader.domain.model.BackupNote
import com.example.pdfreader.domain.model.BackupReadingSession
import com.example.pdfreader.domain.model.BookFlowBackupPayload
import com.example.pdfreader.domain.model.DailyReadingStat
import com.example.pdfreader.domain.model.PdfAnnotationOp
import com.example.pdfreader.domain.model.ReadingAnalyticsSummary
import com.example.pdfreader.pdf.processing.PdfManipulationEngine
import com.example.pdfreader.pdf.renderer.PdfDocumentEngine
import com.example.pdfreader.utils.AppLogger
import com.example.pdfreader.utils.FileUtils
import com.example.pdfreader.utils.PdfError
import com.example.pdfreader.utils.toPdfError
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale

data class ImportOutcome(
    val document: PdfDocumentEntity,
    val wasDuplicate: Boolean = false
)

class PdfLibraryRepository(
    private val context: Context,
    private val db: PdfReaderDatabase,
    private val documentEngine: PdfDocumentEngine,
    private val manipulationEngine: PdfManipulationEngine,
    private val prefsRepository: UserPreferencesRepository
) {
    private val json = Json { ignoreUnknownKeys = true; prettyPrint = true }

    private val docDao = db.pdfDocumentDao()
    private val folderDao = db.folderDao()
    private val bookmarkDao = db.bookmarkDao()
    private val noteDao = db.noteDao()
    private val annotationDao = db.annotationDao()
    private val sessionDao = db.readingSessionDao()
    private val searchHistoryDao = db.searchHistoryDao()
    private val activityDao = db.activityLogDao()

    val allDocuments: Flow<List<PdfDocumentEntity>> = docDao.observeAllActive()
    val recentDocuments: Flow<List<PdfDocumentEntity>> = docDao.observeRecentlyOpened(20)
    val favoriteDocuments: Flow<List<PdfDocumentEntity>> = docDao.observeFavorites()
    val trashDocuments: Flow<List<PdfDocumentEntity>> = docDao.observeTrash()
    val allFolders: Flow<List<FolderEntity>> = folderDao.observeAllFolders()
    val allBookmarks: Flow<List<BookmarkEntity>> = bookmarkDao.observeAllBookmarks()
    val allNotes: Flow<List<NoteEntity>> = noteDao.observeAllNotes()
    val allReadingSessions: Flow<List<ReadingSessionEntity>> = sessionDao.observeAllSessions()
    val recentActivity: Flow<List<ActivityLogEntity>> = activityDao.observeRecentActivity(30)
    val allSearchHistory: Flow<List<SearchHistoryEntity>> = searchHistoryDao.observeAllHistory()

    val analyticsSummary: Flow<ReadingAnalyticsSummary> = combine(
        allDocuments,
        allReadingSessions
    ) { docs, sessions ->
        computeAnalyticsSummary(docs, sessions)
    }

    fun observeFolders(parentId: Long?): Flow<List<FolderEntity>> = folderDao.observeFolders(parentId)
    fun observeDocumentsInFolder(folderId: Long?): Flow<List<PdfDocumentEntity>> = docDao.observeByFolder(folderId)
    fun observeDocument(id: Long): Flow<PdfDocumentEntity?> = docDao.observeById(id)
    fun observeBookmarks(documentId: Long): Flow<List<BookmarkEntity>> = bookmarkDao.observeForDocument(documentId)
    fun observeNotes(documentId: Long): Flow<List<NoteEntity>> = noteDao.observeForDocument(documentId)
    fun observeSearchHistory(documentId: Long?): Flow<List<SearchHistoryEntity>> = searchHistoryDao.observeHistory(documentId)

    suspend fun getDocumentById(id: Long): PdfDocumentEntity? = docDao.getById(id)

    /**
     * Checks whether a document's underlying local file or scoped-storage SAF URI is still accessible.
     */
    fun isDocumentAccessible(doc: PdfDocumentEntity): Boolean {
        return if (doc.isUriBacked) {
            val uri = doc.originalUri?.let { runCatching { Uri.parse(it) }.getOrNull() } ?: return false
            FileUtils.isUriReadable(context, uri)
        } else {
            val f = File(doc.filePath)
            f.exists() && f.canRead()
        }
    }

    /**
     * Ensures first-launch users have a real multi-chapter BookFlow hardcover starter book
     * ("The Art of Slow Reading.pdf") with Table of Contents & author metadata so every feature works immediately.
     */
    suspend fun seedWelcomeGuideIfNeeded() = withContext(Dispatchers.IO) {
        try {
            val prefs = prefsRepository.preferencesFlow.first()
            if (prefs.sampleGuideSeeded) return@withContext
            val existing = docDao.getAllActiveOnce()
            if (existing.isEmpty()) {
                val targetFile = FileUtils.uniqueFile(FileUtils.pdfStorageDir(context), "The Art of Slow Reading.pdf")
                val created = manipulationEngine.createBookFlowStarterBook(targetFile)
                if (created.isSuccess) {
                    registerLocalPdfFile(
                        file = targetFile,
                        displayName = "The Art of Slow Reading.pdf",
                        folderId = null,
                        activityType = ActivityType.CREATED,
                        details = "BookFlow curated edition"
                    )
                }
            }
            prefsRepository.markSampleGuideSeeded()
        } catch (e: Throwable) {
            AppLogger.e("PdfLibraryRepo", "Failed seeding BookFlow starter book", e)
        }
    }

    /**
     * Imports a PDF from an Android Storage Access Framework content URI.
     * - Prevents unnecessary duplication of large PDF files in app storage whenever persistable SAF URI
     *   access is granted and directly readable via ParcelFileDescriptor!
     * - Automatically detects duplicate documents via URI or SHA-256 content fingerprint.
     * - Extracts PDF metadata (Title, Author, Subject, page count, searchable text flag) and cover thumbnail.
     */
    suspend fun importPdfFromUri(
        uri: Uri,
        folderId: Long? = null
    ): Result<PdfDocumentEntity> = importPdfFromUriWithStatus(uri, folderId).map { it.document }

    suspend fun importPdfFromUriWithStatus(
        uri: Uri,
        folderId: Long? = null
    ): Result<ImportOutcome> = withContext(Dispatchers.IO) {
        try {
            val uriStr = uri.toString()

            // 1. Check exact URI duplicate first
            docDao.getByOriginalUri(uriStr)?.let { existing ->
                if (isDocumentAccessible(existing)) {
                    return@withContext Result.success(ImportOutcome(existing, wasDuplicate = true))
                }
            }

            // 2. Attempt persistable read permission for zero-duplication Scoped Storage access
            val persistableGranted = runCatching {
                context.contentResolver.takePersistableUriPermission(
                    uri,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION
                )
                FileUtils.isUriReadable(context, uri)
            }.getOrDefault(false)

            val rawName = FileUtils.queryDisplayName(context, uri)
            val safeName = FileUtils.sanitizeFileName(rawName, ensurePdfExtension = true)
            val uriSize = FileUtils.queryFileSize(context, uri)

            // 3. Validate PDF header & compute fingerprint for duplicate detection
            if (persistableGranted && FileUtils.isValidPdfUri(context, uri)) {
                val fingerprint = FileUtils.computeUriFingerprint(context, uri, uriSize)
                if (fingerprint != null) {
                    docDao.getByFingerprint(fingerprint)?.let { dup ->
                        if (isDocumentAccessible(dup)) {
                            return@withContext Result.success(ImportOutcome(dup, wasDuplicate = true))
                        }
                    }
                }

                // Register directly against the persistable SAF URI (zero large-file duplication!)
                val docKey = "uri_${uriStr.hashCode()}_${System.currentTimeMillis()}"
                val inspection = documentEngine.inspectPdfSource(file = null, contentUri = uri, docKey = docKey)
                val now = System.currentTimeMillis()
                val preferredTitle = inspection.title?.takeIf { it.length >= 2 } ?: FileUtils.cleanBookTitle(safeName)

                val fresh = PdfDocumentEntity(
                    displayName = if (preferredTitle.endsWith(".pdf", true)) preferredTitle else safeName,
                    author = inspection.author.orEmpty(),
                    subject = inspection.subject.orEmpty(),
                    filePath = uriStr, // unique index key for URI-backed docs
                    originalUri = uriStr,
                    isUriBacked = true,
                    contentFingerprint = fingerprint,
                    isTextSearchable = inspection.isTextSearchable,
                    folderId = folderId,
                    fileSizeBytes = uriSize,
                    pageCount = inspection.pageCount,
                    isPasswordProtected = inspection.isPasswordProtected,
                    thumbnailPath = inspection.thumbnailPath,
                    createdAt = now,
                    lastModifiedAt = now
                )
                val id = docDao.insert(fresh)
                val saved = fresh.copy(id = id)
                logActivity(saved.id, saved.displayName, ActivityType.IMPORTED, FileUtils.formatFileSize(saved.fileSizeBytes))
                return@withContext Result.success(ImportOutcome(saved, wasDuplicate = false))
            }

            // Fallback: copy to app storage only when provider did not grant persistable URI read access
            val destFile = FileUtils.uniqueFile(FileUtils.pdfStorageDir(context), safeName)
            FileUtils.copyUriToFile(context, uri, destFile)

            if (!FileUtils.isValidPdfFile(destFile)) {
                destFile.delete()
                return@withContext Result.failure(IllegalArgumentException(PdfError.InvalidFormat().userMessage))
            }

            val fingerprint = FileUtils.computeFileFingerprint(destFile)
            if (fingerprint != null) {
                docDao.getByFingerprint(fingerprint)?.let { dup ->
                    if (isDocumentAccessible(dup)) {
                        destFile.delete()
                        return@withContext Result.success(ImportOutcome(dup, wasDuplicate = true))
                    }
                }
            }

            val entity = registerLocalPdfFile(
                file = destFile,
                displayName = safeName,
                originalUri = uriStr,
                folderId = folderId,
                activityType = ActivityType.IMPORTED,
                details = FileUtils.formatFileSize(destFile.length()),
                fingerprint = fingerprint
            )
            Result.success(ImportOutcome(entity, wasDuplicate = false))
        } catch (e: Throwable) {
            val pdfErr = e.toPdfError("Import PDF failed")
            Result.failure(IllegalStateException(pdfErr.userMessage, e))
        }
    }

    /**
     * Relinks a missing/moved book entry to a newly selected SAF URI while preserving
     * reading progress, bookmarks, notes, annotations, and analytics.
     */
    suspend fun relinkDocumentToUri(documentId: Long, newUri: Uri): Result<PdfDocumentEntity> = withContext(Dispatchers.IO) {
        try {
            val doc = docDao.getById(documentId)
                ?: return@withContext Result.failure(IllegalStateException(PdfError.FileNotFound().userMessage))
            runCatching {
                context.contentResolver.takePersistableUriPermission(newUri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            if (!FileUtils.isValidPdfUri(context, newUri)) {
                return@withContext Result.failure(IllegalArgumentException(PdfError.InvalidFormat().userMessage))
            }
            val uriStr = newUri.toString()
            val size = FileUtils.queryFileSize(context, newUri)
            val inspection = documentEngine.inspectPdfSource(null, newUri, "relink_${doc.id}_${System.currentTimeMillis()}")
            val updated = doc.copy(
                filePath = uriStr,
                originalUri = uriStr,
                isUriBacked = true,
                fileSizeBytes = if (size > 0L) size else doc.fileSizeBytes,
                pageCount = if (inspection.pageCount > 0) inspection.pageCount else doc.pageCount,
                thumbnailPath = inspection.thumbnailPath ?: doc.thumbnailPath,
                author = inspection.author?.ifBlank { doc.author } ?: doc.author,
                isTextSearchable = inspection.isTextSearchable ?: doc.isTextSearchable,
                lastModifiedAt = System.currentTimeMillis()
            )
            docDao.update(updated)
            Result.success(updated)
        } catch (e: Throwable) {
            Result.failure(e)
        }
    }

    /**
     * Registers an already-created local PDF file into the Room library.
     */
    suspend fun registerLocalPdfFile(
        file: File,
        displayName: String = file.name,
        originalUri: String? = null,
        folderId: Long? = null,
        activityType: ActivityType = ActivityType.CREATED,
        details: String = "",
        fingerprint: String? = null
    ): PdfDocumentEntity = withContext(Dispatchers.IO) {
        val existing = docDao.getByFilePath(file.absolutePath)
        val docKey = "${file.nameWithoutExtension}_${System.currentTimeMillis()}"
        val inspection = documentEngine.inspectPdfSource(file = file, contentUri = null, docKey = docKey)
        val computedFp = fingerprint ?: FileUtils.computeFileFingerprint(file)
        val now = System.currentTimeMillis()

        val entity = if (existing != null) {
            val updated = existing.copy(
                displayName = displayName,
                author = inspection.author?.ifBlank { existing.author } ?: existing.author,
                subject = inspection.subject?.ifBlank { existing.subject } ?: existing.subject,
                fileSizeBytes = file.length(),
                pageCount = if (inspection.pageCount > 0) inspection.pageCount else existing.pageCount,
                isPasswordProtected = inspection.isPasswordProtected,
                isTextSearchable = inspection.isTextSearchable ?: existing.isTextSearchable,
                contentFingerprint = computedFp ?: existing.contentFingerprint,
                thumbnailPath = inspection.thumbnailPath ?: existing.thumbnailPath,
                lastModifiedAt = now,
                isDeleted = false,
                deletedAt = null
            )
            docDao.update(updated)
            updated
        } else {
            val fresh = PdfDocumentEntity(
                displayName = displayName,
                author = inspection.author.orEmpty(),
                subject = inspection.subject.orEmpty(),
                filePath = file.absolutePath,
                originalUri = originalUri,
                isUriBacked = false,
                contentFingerprint = computedFp,
                isTextSearchable = inspection.isTextSearchable,
                folderId = folderId,
                fileSizeBytes = file.length(),
                pageCount = inspection.pageCount,
                isPasswordProtected = inspection.isPasswordProtected,
                thumbnailPath = inspection.thumbnailPath,
                createdAt = now,
                lastModifiedAt = now
            )
            val id = docDao.insert(fresh)
            fresh.copy(id = id)
        }

        logActivity(entity.id, entity.displayName, activityType, details.ifBlank { "${entity.pageCount} pages" })
        entity
    }

    suspend fun toggleFavorite(id: Long, currentlyFavorite: Boolean) {
        docDao.setFavorite(id, !currentlyFavorite)
    }

    suspend fun updateReadingProgress(documentId: Long, currentPage: Int, totalPages: Int) {
        val safeTotal = totalPages.coerceAtLeast(1)
        val progress = ((currentPage + 1).toFloat() / safeTotal.toFloat()).coerceIn(0f, 1f)
        val now = System.currentTimeMillis()
        val completedTimestamp = if (progress >= 0.99f && safeTotal > 1) now else null
        docDao.updateReadingProgress(
            id = documentId,
            page = currentPage.coerceIn(0, safeTotal - 1),
            totalPages = totalPages,
            progress = progress,
            openedAt = now,
            completedAt = completedTimestamp
        )
    }

    /**
     * Records a verified foreground-only reading session into Room analytics.
     */
    suspend fun recordReadingSession(
        documentId: Long,
        durationSeconds: Long,
        pagesRead: Int
    ) = withContext(Dispatchers.IO) {
        if (durationSeconds < 2L && pagesRead <= 0) return@withContext
        val clampedDuration = durationSeconds.coerceIn(0L, 6L * 3600L)
        val dateKey = FileUtils.dateKeyFor()
        sessionDao.insert(
            ReadingSessionEntity(
                documentId = documentId,
                dateKey = dateKey,
                startedAt = System.currentTimeMillis() - (clampedDuration * 1000L),
                durationSeconds = clampedDuration,
                pagesRead = pagesRead.coerceAtLeast(0)
            )
        )
        if (clampedDuration > 0L) {
            docDao.addReadingSeconds(documentId, clampedDuration)
        }
    }

    suspend fun recordDocumentOpened(document: PdfDocumentEntity) {
        val now = System.currentTimeMillis()
        docDao.update(document.copy(lastOpenedAt = now))
        logActivity(document.id, document.displayName, ActivityType.OPENED, "Page ${document.lastPageRead + 1}")
    }

    suspend fun updateSearchableStatus(documentId: Long, searchable: Boolean) {
        docDao.updateSearchableStatus(documentId, searchable)
    }

    suspend fun renameDocument(document: PdfDocumentEntity, newRawName: String): Result<PdfDocumentEntity> = withContext(Dispatchers.IO) {
        try {
            val safeName = FileUtils.sanitizeFileName(newRawName, ensurePdfExtension = true)
            val updated = document.copy(displayName = safeName, lastModifiedAt = System.currentTimeMillis())
            docDao.rename(document.id, safeName, updated.lastModifiedAt)
            logActivity(document.id, safeName, ActivityType.RENAMED, "Renamed from ${document.displayName}")
            Result.success(updated)
        } catch (e: Throwable) {
            AppLogger.e("PdfLibraryRepo", "Rename failed", e)
            Result.failure(e)
        }
    }

    suspend fun copyDocument(document: PdfDocumentEntity, targetFolderId: Long? = document.folderId): Result<PdfDocumentEntity> = withContext(Dispatchers.IO) {
        try {
            val baseName = FileUtils.cleanBookTitle(document.displayName)
            val dest = FileUtils.uniqueFile(FileUtils.pdfStorageDir(context), "${baseName}_copy.pdf")
            if (document.isUriBacked) {
                val uri = document.originalUri?.let { Uri.parse(it) }
                    ?: return@withContext Result.failure(IllegalStateException(PdfError.FileNotFound().userMessage))
                FileUtils.copyUriToFile(context, uri, dest)
            } else {
                val src = File(document.filePath)
                if (!src.exists()) return@withContext Result.failure(IllegalStateException(PdfError.FileNotFound().userMessage))
                src.copyTo(dest, overwrite = true)
            }
            val created = registerLocalPdfFile(
                file = dest,
                displayName = dest.name,
                folderId = targetFolderId,
                activityType = ActivityType.CREATED,
                details = "Copied from ${document.displayName}"
            )
            Result.success(created)
        } catch (e: Throwable) {
            AppLogger.e("PdfLibraryRepo", "Copy failed", e)
            Result.failure(e)
        }
    }

    suspend fun moveDocumentToFolder(documentId: Long, folderId: Long?) {
        docDao.moveToFolder(documentId, folderId)
    }

    suspend fun softDeleteDocument(documentId: Long) {
        docDao.softDelete(documentId, System.currentTimeMillis())
    }

    suspend fun restoreDocument(documentId: Long) {
        docDao.restore(documentId)
    }

    suspend fun permanentlyDeleteDocument(document: PdfDocumentEntity) = withContext(Dispatchers.IO) {
        // Only delete physical file if it lives inside our app-private directory (never touch user's SAF files)
        if (!document.isUriBacked) {
            runCatching { File(document.filePath).delete() }
        }
        document.thumbnailPath?.let { path -> runCatching { File(path).delete() } }
        docDao.hardDeleteById(document.id)
    }

    suspend fun emptyTrash() = withContext(Dispatchers.IO) {
        val trashed = trashDocuments.first()
        trashed.forEach { doc ->
            if (!doc.isUriBacked) {
                runCatching { File(doc.filePath).delete() }
            }
            doc.thumbnailPath?.let { path -> runCatching { File(path).delete() } }
        }
        docDao.emptyTrash()
    }

    suspend fun createFolder(name: String, parentId: Long? = null, colorHex: Long = 0xFF7A4B2A): Result<FolderEntity> {
        val clean = name.trim().take(60)
        if (clean.isEmpty()) return Result.failure(IllegalArgumentException("Collection name cannot be empty."))
        val entity = FolderEntity(name = clean, parentId = parentId, colorHex = colorHex)
        val id = folderDao.insert(entity)
        return Result.success(entity.copy(id = id))
    }

    suspend fun renameFolder(folder: FolderEntity, newName: String) {
        val clean = newName.trim().take(60)
        if (clean.isNotEmpty()) {
            folderDao.update(folder.copy(name = clean))
        }
    }

    suspend fun deleteFolder(folder: FolderEntity) {
        val docsInFolder = docDao.observeByFolder(folder.id).first()
        docsInFolder.forEach { doc -> docDao.moveToFolder(doc.id, folder.parentId) }
        folderDao.delete(folder)
    }

    suspend fun toggleBookmark(documentId: Long, documentName: String, pageIndex: Int, label: String? = null): Boolean {
        val existing = bookmarkDao.getBookmark(documentId, pageIndex)
        return if (existing != null) {
            bookmarkDao.deleteById(existing.id)
            false
        } else {
            val title = label?.takeIf { it.isNotBlank() } ?: "Page ${pageIndex + 1}"
            bookmarkDao.upsert(BookmarkEntity(documentId = documentId, pageIndex = pageIndex, label = title))
            logActivity(documentId, documentName, ActivityType.BOOKMARKED, title)
            true
        }
    }

    suspend fun deleteBookmark(bookmarkId: Long) {
        bookmarkDao.deleteById(bookmarkId)
    }

    // --- Personal Notes ---

    suspend fun addOrUpdateNote(
        documentId: Long,
        documentName: String,
        pageIndex: Int,
        content: String,
        excerpt: String = "",
        colorArgb: Long = 0xFFC59A4B,
        existingId: Long = 0L
    ): NoteEntity {
        val now = System.currentTimeMillis()
        val note = NoteEntity(
            id = existingId,
            documentId = documentId,
            pageIndex = pageIndex,
            excerpt = excerpt.trim(),
            content = content.trim(),
            colorArgb = colorArgb,
            createdAt = now,
            updatedAt = now
        )
        val id = noteDao.upsert(note)
        if (existingId == 0L) {
            logActivity(documentId, documentName, ActivityType.NOTED, "Page ${pageIndex + 1}")
        }
        return note.copy(id = id)
    }

    suspend fun deleteNote(noteId: Long) {
        noteDao.deleteById(noteId)
    }

    // --- Annotations Overlay Layer (persisted locally for all PDFs, including read-only SAF PDFs) ---

    suspend fun saveDraftAnnotations(documentId: Long, ops: List<PdfAnnotationOp>) = withContext(Dispatchers.IO) {
        try {
            annotationDao.clearForDocument(documentId)
            if (ops.isNotEmpty()) {
                val entities = ops.map { op ->
                    AnnotationEntity(
                        id = op.id,
                        documentId = documentId,
                        pageIndex = op.pageIndex,
                        toolType = op.toolType.name,
                        payloadJson = json.encodeToString(op),
                        createdAt = op.createdAt
                    )
                }
                annotationDao.upsertAll(entities)
            }
        } catch (e: Throwable) {
            AppLogger.e("PdfLibraryRepo", "Failed saving annotations", e)
        }
    }

    suspend fun loadDraftAnnotations(documentId: Long): List<PdfAnnotationOp> = withContext(Dispatchers.IO) {
        try {
            annotationDao.getForDocumentOnce(documentId).mapNotNull { entity ->
                runCatching { json.decodeFromString<PdfAnnotationOp>(entity.payloadJson) }.getOrNull()
            }
        } catch (e: Throwable) {
            AppLogger.e("PdfLibraryRepo", "Failed loading annotations", e)
            emptyList()
        }
    }

    suspend fun clearDraftAnnotations(documentId: Long) {
        annotationDao.clearForDocument(documentId)
    }

    suspend fun addSearchHistory(query: String, documentId: Long? = null) {
        val trimmed = query.trim()
        if (trimmed.length < 2) return
        searchHistoryDao.deleteDuplicate(trimmed, documentId)
        searchHistoryDao.insert(SearchHistoryEntity(documentId = documentId, query = trimmed))
    }

    suspend fun clearSearchHistory() {
        searchHistoryDao.clearAll()
    }

    suspend fun clearRecentHistory() {
        docDao.clearRecentHistory()
        activityDao.clearAll()
    }

    suspend fun logActivity(documentId: Long?, documentName: String, type: ActivityType, details: String = "") {
        runCatching {
            activityDao.insert(
                ActivityLogEntity(
                    documentId = documentId,
                    documentName = documentName,
                    actionType = type.name,
                    details = details
                )
            )
        }
    }

    suspend fun refreshDocumentFileStats(documentId: Long) = withContext(Dispatchers.IO) {
        val doc = docDao.getById(documentId) ?: return@withContext
        val file = if (!doc.isUriBacked) File(doc.filePath) else null
        val uri = if (doc.isUriBacked) doc.originalUri?.let { Uri.parse(it) } else null
        if (file != null && !file.exists()) return@withContext
        if (uri != null && !FileUtils.isUriReadable(context, uri)) return@withContext

        val inspection = documentEngine.inspectPdfSource(file, uri, "${doc.id}_${System.currentTimeMillis()}")
        val size = file?.length() ?: uri?.let { FileUtils.queryFileSize(context, it) } ?: doc.fileSizeBytes
        docDao.update(
            doc.copy(
                fileSizeBytes = size,
                pageCount = if (inspection.pageCount > 0) inspection.pageCount else doc.pageCount,
                isPasswordProtected = inspection.isPasswordProtected,
                author = inspection.author?.ifBlank { doc.author } ?: doc.author,
                isTextSearchable = inspection.isTextSearchable ?: doc.isTextSearchable,
                thumbnailPath = inspection.thumbnailPath ?: doc.thumbnailPath,
                lastModifiedAt = System.currentTimeMillis()
            )
        )
    }

    // --- Backup & Restore Reading Metadata (JSON via SAF) ---

    suspend fun exportMetadataBackup(destinationUri: Uri): Result<Int> = withContext(Dispatchers.IO) {
        try {
            val folders = folderDao.getAllOnce()
            val folderNameById = folders.associate { it.id to it.name }
            val docs = docDao.getAllActiveOnce()
            val docPathById = docs.associate { it.id to it.filePath }
            val bookmarks = bookmarkDao.getAllOnce()
            val notes = noteDao.getAllOnce()
            val annotations = annotationDao.getAllOnce()
            val sessions = sessionDao.getAllOnce()

            val payload = BookFlowBackupPayload(
                version = 1,
                exportedAt = System.currentTimeMillis(),
                collections = folders.map { BackupCollection(it.name, it.colorHex) },
                books = docs.map {
                    BackupBook(
                        displayName = it.displayName,
                        author = it.author,
                        filePath = it.filePath,
                        sourceUri = it.originalUri,
                        collectionName = it.folderId?.let { fid -> folderNameById[fid] },
                        pageCount = it.pageCount,
                        lastPageRead = it.lastPageRead,
                        readingProgress = it.readingProgress,
                        isFavorite = it.isFavorite,
                        totalReadingSeconds = it.totalReadingSeconds,
                        lastOpenedAt = it.lastOpenedAt
                    )
                },
                bookmarks = bookmarks.mapNotNull { b ->
                    val path = docPathById[b.documentId] ?: return@mapNotNull null
                    BackupBookmark(path, b.pageIndex, b.label, b.createdAt)
                },
                notes = notes.mapNotNull { n ->
                    val path = docPathById[n.documentId] ?: return@mapNotNull null
                    BackupNote(path, n.pageIndex, n.excerpt, n.content, n.colorArgb, n.createdAt)
                },
                annotations = annotations.mapNotNull { a ->
                    val path = docPathById[a.documentId] ?: return@mapNotNull null
                    BackupAnnotation(a.id, path, a.pageIndex, a.toolType, a.payloadJson, a.createdAt)
                },
                readingSessions = sessions.mapNotNull { s ->
                    val path = docPathById[s.documentId] ?: return@mapNotNull null
                    BackupReadingSession(path, s.dateKey, s.startedAt, s.durationSeconds, s.pagesRead)
                }
            )

            val encoded = json.encodeToString(payload)
            context.contentResolver.openOutputStream(destinationUri)?.use { out ->
                out.write(encoded.toByteArray(Charsets.UTF_8))
                out.flush()
            } ?: return@withContext Result.failure(IllegalStateException("Unable to write backup file"))
            Result.success(docs.size)
        } catch (e: Throwable) {
            AppLogger.e("PdfLibraryRepo", "Backup export failed", e)
            Result.failure(e)
        }
    }

    suspend fun restoreMetadataBackup(sourceUri: Uri): Result<String> = withContext(Dispatchers.IO) {
        try {
            val raw = context.contentResolver.openInputStream(sourceUri)?.bufferedReader()?.use { it.readText() }
                ?: return@withContext Result.failure(IllegalStateException("Unable to read backup file"))
            val payload = json.decodeFromString<BookFlowBackupPayload>(raw)

            val folderIdByName = mutableMapOf<String, Long>()
            for (c in payload.collections) {
                val existing = folderDao.getByName(c.name)
                val id = existing?.id ?: folderDao.insert(FolderEntity(name = c.name, colorHex = c.colorHex))
                folderIdByName[c.name] = id
            }

            val docIdByPath = mutableMapOf<String, Long>()
            var restoredBooks = 0
            for (b in payload.books) {
                val existing = docDao.getByFilePath(b.filePath)
                    ?: b.sourceUri?.let { docDao.getByOriginalUri(it) }
                if (existing != null) {
                    val updated = existing.copy(
                        displayName = b.displayName,
                        author = b.author.ifBlank { existing.author },
                        folderId = b.collectionName?.let { folderIdByName[it] } ?: existing.folderId,
                        lastPageRead = maxOf(existing.lastPageRead, b.lastPageRead),
                        readingProgress = maxOf(existing.readingProgress, b.readingProgress),
                        isFavorite = existing.isFavorite || b.isFavorite,
                        totalReadingSeconds = maxOf(existing.totalReadingSeconds, b.totalReadingSeconds),
                        lastOpenedAt = maxOf(existing.lastOpenedAt, b.lastOpenedAt)
                    )
                    docDao.update(updated)
                    docIdByPath[b.filePath] = existing.id
                    restoredBooks++
                }
            }

            var restoredItems = 0
            for (bm in payload.bookmarks) {
                val docId = docIdByPath[bm.bookFilePath] ?: continue
                if (bookmarkDao.getBookmark(docId, bm.pageIndex) == null) {
                    bookmarkDao.upsert(BookmarkEntity(documentId = docId, pageIndex = bm.pageIndex, label = bm.label, createdAt = bm.createdAt))
                    restoredItems++
                }
            }
            for (n in payload.notes) {
                val docId = docIdByPath[n.bookFilePath] ?: continue
                noteDao.upsert(NoteEntity(documentId = docId, pageIndex = n.pageIndex, excerpt = n.excerpt, content = n.content, colorArgb = n.colorArgb, createdAt = n.createdAt, updatedAt = n.createdAt))
                restoredItems++
            }
            val annByDoc = payload.annotations.groupBy { it.bookFilePath }
            for ((path, list) in annByDoc) {
                val docId = docIdByPath[path] ?: continue
                annotationDao.upsertAll(list.map {
                    AnnotationEntity(it.id, docId, it.pageIndex, it.toolType, it.payloadJson, it.createdAt)
                })
                restoredItems += list.size
            }
            for (s in payload.readingSessions) {
                val docId = docIdByPath[s.bookFilePath] ?: continue
                sessionDao.insert(ReadingSessionEntity(documentId = docId, dateKey = s.dateKey, startedAt = s.startedAt, durationSeconds = s.durationSeconds, pagesRead = s.pagesRead))
            }

            Result.success("Restored $restoredBooks book(s) and $restoredItems bookmarks, notes & highlights")
        } catch (e: Throwable) {
            AppLogger.e("PdfLibraryRepo", "Backup restore failed", e)
            Result.failure(e)
        }
    }

    private fun computeAnalyticsSummary(
        docs: List<PdfDocumentEntity>,
        sessions: List<ReadingSessionEntity>
    ): ReadingAnalyticsSummary {
        val totalBooks = docs.size
        val booksCompleted = docs.count { it.readingProgress >= 0.98f || it.completedAt != null }
        val currentlyReading = docs.count { it.lastOpenedAt > 0L && it.readingProgress < 0.98f && it.completedAt == null }
        val totalReadingSeconds = maxOf(
            sessions.sumOf { it.durationSeconds },
            docs.sumOf { it.totalReadingSeconds }
        )

        val todayKey = FileUtils.dateKeyFor()
        val sessionsByDay = sessions.groupBy { it.dateKey }
        val todaySessions = sessionsByDay[todayKey].orEmpty()
        val pagesToday = todaySessions.sumOf { it.pagesRead }
        val secondsToday = todaySessions.sumOf { it.durationSeconds }

        val weekly = FileUtils.last7DayKeysWithLabels().map { (key, label) ->
            val dayList = sessionsByDay[key].orEmpty()
            DailyReadingStat(
                dateKey = key,
                dayLabel = label,
                durationSeconds = dayList.sumOf { it.durationSeconds },
                pagesRead = dayList.sumOf { it.pagesRead }
            )
        }

        // Compute consecutive reading streak ending today (or yesterday if not yet read today)
        val activeDays = sessionsByDay.filterValues { list ->
            list.sumOf { it.durationSeconds } > 0L || list.sumOf { it.pagesRead } > 0
        }.keys

        var streak = 0
        val fmt = SimpleDateFormat("yyyy-MM-dd", Locale.US)
        val cal = Calendar.getInstance()
        val todayActive = activeDays.contains(fmt.format(cal.time))
        if (!todayActive) {
            cal.add(Calendar.DAY_OF_YEAR, -1)
        }
        while (activeDays.contains(fmt.format(cal.time))) {
            streak++
            cal.add(Calendar.DAY_OF_YEAR, -1)
        }

        return ReadingAnalyticsSummary(
            totalBooks = totalBooks,
            booksCompleted = booksCompleted,
            currentlyReading = currentlyReading,
            totalReadingSeconds = totalReadingSeconds,
            pagesReadToday = pagesToday,
            readingSecondsToday = secondsToday,
            currentStreakDays = streak,
            weeklyActivity = weekly
        )
    }
}
