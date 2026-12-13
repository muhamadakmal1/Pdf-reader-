package com.example.pdfreader.data.database.dao

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import com.example.pdfreader.data.database.entity.ActivityLogEntity
import com.example.pdfreader.data.database.entity.AnnotationEntity
import com.example.pdfreader.data.database.entity.BookmarkEntity
import com.example.pdfreader.data.database.entity.FolderEntity
import com.example.pdfreader.data.database.entity.NoteEntity
import com.example.pdfreader.data.database.entity.PdfDocumentEntity
import com.example.pdfreader.data.database.entity.ReadingSessionEntity
import com.example.pdfreader.data.database.entity.SearchHistoryEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface PdfDocumentDao {
    @Query("SELECT * FROM pdf_documents WHERE isDeleted = 0 ORDER BY lastModifiedAt DESC")
    fun observeAllActive(): Flow<List<PdfDocumentEntity>>

    @Query("SELECT * FROM pdf_documents WHERE isDeleted = 0 AND lastOpenedAt > 0 ORDER BY lastOpenedAt DESC LIMIT :limit")
    fun observeRecentlyOpened(limit: Int = 20): Flow<List<PdfDocumentEntity>>

    @Query("SELECT * FROM pdf_documents WHERE isDeleted = 0 AND isFavorite = 1 ORDER BY lastModifiedAt DESC")
    fun observeFavorites(): Flow<List<PdfDocumentEntity>>

    @Query("SELECT * FROM pdf_documents WHERE isDeleted = 1 ORDER BY deletedAt DESC")
    fun observeTrash(): Flow<List<PdfDocumentEntity>>

    @Query("SELECT * FROM pdf_documents WHERE isDeleted = 0 AND (:folderId IS NULL AND folderId IS NULL OR folderId = :folderId) ORDER BY displayName ASC")
    fun observeByFolder(folderId: Long?): Flow<List<PdfDocumentEntity>>

    @Query("SELECT * FROM pdf_documents WHERE id = :id LIMIT 1")
    fun observeById(id: Long): Flow<PdfDocumentEntity?>

    @Query("SELECT * FROM pdf_documents WHERE id = :id LIMIT 1")
    suspend fun getById(id: Long): PdfDocumentEntity?

    @Query("SELECT * FROM pdf_documents WHERE filePath = :filePath LIMIT 1")
    suspend fun getByFilePath(filePath: String): PdfDocumentEntity?

    @Query("SELECT * FROM pdf_documents WHERE isDeleted = 0 AND originalUri = :uri LIMIT 1")
    suspend fun getByOriginalUri(uri: String): PdfDocumentEntity?

    @Query("SELECT * FROM pdf_documents WHERE isDeleted = 0 AND contentFingerprint = :fingerprint LIMIT 1")
    suspend fun getByFingerprint(fingerprint: String): PdfDocumentEntity?

    @Query("SELECT * FROM pdf_documents WHERE isDeleted = 0")
    suspend fun getAllActiveOnce(): List<PdfDocumentEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(doc: PdfDocumentEntity): Long

    @Update
    suspend fun update(doc: PdfDocumentEntity)

    @Query("UPDATE pdf_documents SET isFavorite = :isFavorite WHERE id = :id")
    suspend fun setFavorite(id: Long, isFavorite: Boolean)

    @Query(
        """
        UPDATE pdf_documents 
        SET lastPageRead = :page, pageCount = :totalPages, readingProgress = :progress, 
            lastOpenedAt = :openedAt, completedAt = CASE WHEN :completedAt IS NOT NULL THEN :completedAt ELSE completedAt END
        WHERE id = :id
        """
    )
    suspend fun updateReadingProgress(
        id: Long,
        page: Int,
        totalPages: Int,
        progress: Float,
        openedAt: Long,
        completedAt: Long?
    )

    @Query("UPDATE pdf_documents SET totalReadingSeconds = totalReadingSeconds + :deltaSeconds WHERE id = :id")
    suspend fun addReadingSeconds(id: Long, deltaSeconds: Long)

    @Query("UPDATE pdf_documents SET displayName = :newName, lastModifiedAt = :modifiedAt WHERE id = :id")
    suspend fun rename(id: Long, newName: String, modifiedAt: Long)

    @Query("UPDATE pdf_documents SET folderId = :folderId WHERE id = :id")
    suspend fun moveToFolder(id: Long, folderId: Long?)

    @Query("UPDATE pdf_documents SET isDeleted = 1, deletedAt = :deletedAt WHERE id = :id")
    suspend fun softDelete(id: Long, deletedAt: Long)

    @Query("UPDATE pdf_documents SET isDeleted = 0, deletedAt = NULL WHERE id = :id")
    suspend fun restore(id: Long)

    @Query("UPDATE pdf_documents SET thumbnailPath = :thumbnailPath WHERE id = :id")
    suspend fun updateThumbnail(id: Long, thumbnailPath: String?)

    @Query("UPDATE pdf_documents SET isTextSearchable = :searchable WHERE id = :id")
    suspend fun updateSearchableStatus(id: Long, searchable: Boolean)

    @Query("UPDATE pdf_documents SET lastOpenedAt = 0 WHERE isDeleted = 0")
    suspend fun clearRecentHistory()

    @Query("DELETE FROM pdf_documents WHERE id = :id")
    suspend fun hardDeleteById(id: Long)

    @Query("DELETE FROM pdf_documents WHERE isDeleted = 1")
    suspend fun emptyTrash()
}

@Dao
interface FolderDao {
    @Query("SELECT * FROM folders WHERE (:parentId IS NULL AND parentId IS NULL) OR parentId = :parentId ORDER BY name ASC")
    fun observeFolders(parentId: Long?): Flow<List<FolderEntity>>

    @Query("SELECT * FROM folders ORDER BY name ASC")
    fun observeAllFolders(): Flow<List<FolderEntity>>

    @Query("SELECT * FROM folders ORDER BY name ASC")
    suspend fun getAllOnce(): List<FolderEntity>

    @Query("SELECT * FROM folders WHERE id = :id LIMIT 1")
    suspend fun getById(id: Long): FolderEntity?

    @Query("SELECT * FROM folders WHERE name = :name LIMIT 1")
    suspend fun getByName(name: String): FolderEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(folder: FolderEntity): Long

    @Update
    suspend fun update(folder: FolderEntity)

    @Delete
    suspend fun delete(folder: FolderEntity)
}

@Dao
interface BookmarkDao {
    @Query("SELECT * FROM bookmarks WHERE documentId = :documentId ORDER BY pageIndex ASC")
    fun observeForDocument(documentId: Long): Flow<List<BookmarkEntity>>

    @Query("SELECT * FROM bookmarks ORDER BY createdAt DESC")
    fun observeAllBookmarks(): Flow<List<BookmarkEntity>>

    @Query("SELECT * FROM bookmarks ORDER BY createdAt DESC")
    suspend fun getAllOnce(): List<BookmarkEntity>

    @Query("SELECT * FROM bookmarks WHERE documentId = :documentId AND pageIndex = :pageIndex LIMIT 1")
    suspend fun getBookmark(documentId: Long, pageIndex: Int): BookmarkEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(bookmark: BookmarkEntity): Long

    @Query("DELETE FROM bookmarks WHERE id = :id")
    suspend fun deleteById(id: Long)

    @Query("DELETE FROM bookmarks WHERE documentId = :documentId AND pageIndex = :pageIndex")
    suspend fun deleteByPage(documentId: Long, pageIndex: Int)
}

@Dao
interface NoteDao {
    @Query("SELECT * FROM notes WHERE documentId = :documentId ORDER BY pageIndex ASC, updatedAt DESC")
    fun observeForDocument(documentId: Long): Flow<List<NoteEntity>>

    @Query("SELECT * FROM notes ORDER BY updatedAt DESC")
    fun observeAllNotes(): Flow<List<NoteEntity>>

    @Query("SELECT * FROM notes ORDER BY updatedAt DESC")
    suspend fun getAllOnce(): List<NoteEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(note: NoteEntity): Long

    @Update
    suspend fun update(note: NoteEntity)

    @Query("DELETE FROM notes WHERE id = :id")
    suspend fun deleteById(id: Long)
}

@Dao
interface AnnotationDao {
    @Query("SELECT * FROM annotations WHERE documentId = :documentId ORDER BY createdAt ASC")
    fun observeForDocument(documentId: Long): Flow<List<AnnotationEntity>>

    @Query("SELECT * FROM annotations WHERE documentId = :documentId ORDER BY createdAt ASC")
    suspend fun getForDocumentOnce(documentId: Long): List<AnnotationEntity>

    @Query("SELECT * FROM annotations ORDER BY createdAt ASC")
    suspend fun getAllOnce(): List<AnnotationEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAll(items: List<AnnotationEntity>)

    @Query("DELETE FROM annotations WHERE documentId = :documentId")
    suspend fun clearForDocument(documentId: Long)
}

@Dao
interface ReadingSessionDao {
    @Query("SELECT * FROM reading_sessions ORDER BY startedAt DESC")
    fun observeAllSessions(): Flow<List<ReadingSessionEntity>>

    @Query("SELECT * FROM reading_sessions ORDER BY startedAt DESC")
    suspend fun getAllOnce(): List<ReadingSessionEntity>

    @Query("SELECT * FROM reading_sessions WHERE dateKey = :dateKey")
    fun observeByDate(dateKey: String): Flow<List<ReadingSessionEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(session: ReadingSessionEntity): Long

    @Query("DELETE FROM reading_sessions")
    suspend fun clearAll()
}

@Dao
interface SearchHistoryDao {
    @Query("SELECT * FROM search_history WHERE documentId IS NULL OR documentId = :documentId ORDER BY timestamp DESC LIMIT 20")
    fun observeHistory(documentId: Long?): Flow<List<SearchHistoryEntity>>

    @Query("SELECT * FROM search_history ORDER BY timestamp DESC LIMIT 25")
    fun observeAllHistory(): Flow<List<SearchHistoryEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(entry: SearchHistoryEntity): Long

    @Query("DELETE FROM search_history WHERE query = :query AND ((:documentId IS NULL AND documentId IS NULL) OR documentId = :documentId)")
    suspend fun deleteDuplicate(query: String, documentId: Long?)

    @Query("DELETE FROM search_history")
    suspend fun clearAll()
}

@Dao
interface ActivityLogDao {
    @Query("SELECT * FROM activity_logs ORDER BY timestamp DESC LIMIT :limit")
    fun observeRecentActivity(limit: Int = 25): Flow<List<ActivityLogEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(entry: ActivityLogEntity): Long

    @Query("DELETE FROM activity_logs")
    suspend fun clearAll()
}
