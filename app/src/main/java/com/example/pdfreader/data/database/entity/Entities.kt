package com.example.pdfreader.data.database.entity

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(tableName = "folders")
data class FolderEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val name: String,
    val parentId: Long? = null,
    val colorHex: Long = 0xFF7A4B2A,
    val createdAt: Long = System.currentTimeMillis()
)

@Entity(
    tableName = "pdf_documents",
    indices = [
        Index(value = ["filePath"], unique = true),
        Index(value = ["folderId"]),
        Index(value = ["isFavorite"]),
        Index(value = ["isDeleted"]),
        Index(value = ["lastOpenedAt"])
    ]
)
data class PdfDocumentEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val displayName: String,
    val author: String = "",
    val subject: String = "",
    val filePath: String,
    val originalUri: String? = null,
    val isUriBacked: Boolean = false,
    val contentFingerprint: String? = null,
    val isTextSearchable: Boolean? = null,
    val folderId: Long? = null,
    val fileSizeBytes: Long = 0L,
    val pageCount: Int = 0,
    val lastPageRead: Int = 0,
    val readingProgress: Float = 0f,
    val totalReadingSeconds: Long = 0L,
    val completedAt: Long? = null,
    val isFavorite: Boolean = false,
    val isPasswordProtected: Boolean = false,
    val isDeleted: Boolean = false,
    val deletedAt: Long? = null,
    val thumbnailPath: String? = null,
    val createdAt: Long = System.currentTimeMillis(),
    val lastModifiedAt: Long = System.currentTimeMillis(),
    val lastOpenedAt: Long = 0L
)

@Entity(
    tableName = "bookmarks",
    foreignKeys = [
        ForeignKey(
            entity = PdfDocumentEntity::class,
            parentColumns = ["id"],
            childColumns = ["documentId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [Index(value = ["documentId", "pageIndex"], unique = true)]
)
data class BookmarkEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val documentId: Long,
    val pageIndex: Int,
    val label: String,
    val createdAt: Long = System.currentTimeMillis()
)

@Entity(
    tableName = "notes",
    foreignKeys = [
        ForeignKey(
            entity = PdfDocumentEntity::class,
            parentColumns = ["id"],
            childColumns = ["documentId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [Index(value = ["documentId", "pageIndex"])]
)
data class NoteEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val documentId: Long,
    val pageIndex: Int,
    val excerpt: String = "",
    val content: String,
    val colorArgb: Long = 0xFFC59A4B,
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis()
)

@Entity(
    tableName = "annotations",
    foreignKeys = [
        ForeignKey(
            entity = PdfDocumentEntity::class,
            parentColumns = ["id"],
            childColumns = ["documentId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [Index(value = ["documentId", "pageIndex"])]
)
data class AnnotationEntity(
    @PrimaryKey val id: String,
    val documentId: Long,
    val pageIndex: Int,
    val toolType: String,
    val payloadJson: String,
    val createdAt: Long = System.currentTimeMillis()
)

@Entity(
    tableName = "reading_sessions",
    foreignKeys = [
        ForeignKey(
            entity = PdfDocumentEntity::class,
            parentColumns = ["id"],
            childColumns = ["documentId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [
        Index(value = ["documentId"]),
        Index(value = ["dateKey"])
    ]
)
data class ReadingSessionEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val documentId: Long,
    val dateKey: String, // yyyy-MM-dd
    val startedAt: Long = System.currentTimeMillis(),
    val durationSeconds: Long = 0L,
    val pagesRead: Int = 0
)

@Entity(
    tableName = "search_history",
    indices = [Index(value = ["timestamp"])]
)
data class SearchHistoryEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val documentId: Long? = null,
    val query: String,
    val timestamp: Long = System.currentTimeMillis()
)

@Entity(
    tableName = "activity_logs",
    indices = [Index(value = ["timestamp"])]
)
data class ActivityLogEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val documentId: Long? = null,
    val documentName: String,
    val actionType: String,
    val details: String = "",
    val timestamp: Long = System.currentTimeMillis()
)
