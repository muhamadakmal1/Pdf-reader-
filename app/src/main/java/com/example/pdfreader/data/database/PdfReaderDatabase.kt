package com.example.pdfreader.data.database

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import com.example.pdfreader.data.database.dao.ActivityLogDao
import com.example.pdfreader.data.database.dao.AnnotationDao
import com.example.pdfreader.data.database.dao.BookmarkDao
import com.example.pdfreader.data.database.dao.FolderDao
import com.example.pdfreader.data.database.dao.NoteDao
import com.example.pdfreader.data.database.dao.PdfDocumentDao
import com.example.pdfreader.data.database.dao.ReadingSessionDao
import com.example.pdfreader.data.database.dao.SearchHistoryDao
import com.example.pdfreader.data.database.entity.ActivityLogEntity
import com.example.pdfreader.data.database.entity.AnnotationEntity
import com.example.pdfreader.data.database.entity.BookmarkEntity
import com.example.pdfreader.data.database.entity.FolderEntity
import com.example.pdfreader.data.database.entity.NoteEntity
import com.example.pdfreader.data.database.entity.PdfDocumentEntity
import com.example.pdfreader.data.database.entity.ReadingSessionEntity
import com.example.pdfreader.data.database.entity.SearchHistoryEntity

@Database(
    entities = [
        PdfDocumentEntity::class,
        FolderEntity::class,
        BookmarkEntity::class,
        NoteEntity::class,
        AnnotationEntity::class,
        ReadingSessionEntity::class,
        SearchHistoryEntity::class,
        ActivityLogEntity::class
    ],
    version = 2,
    exportSchema = false
)
abstract class PdfReaderDatabase : RoomDatabase() {
    abstract fun pdfDocumentDao(): PdfDocumentDao
    abstract fun folderDao(): FolderDao
    abstract fun bookmarkDao(): BookmarkDao
    abstract fun noteDao(): NoteDao
    abstract fun annotationDao(): AnnotationDao
    abstract fun readingSessionDao(): ReadingSessionDao
    abstract fun searchHistoryDao(): SearchHistoryDao
    abstract fun activityLogDao(): ActivityLogDao

    companion object {
        const val DATABASE_NAME = "bookflow_library_db"

        val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE pdf_documents ADD COLUMN author TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE pdf_documents ADD COLUMN subject TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE pdf_documents ADD COLUMN isUriBacked INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE pdf_documents ADD COLUMN contentFingerprint TEXT")
                db.execSQL("ALTER TABLE pdf_documents ADD COLUMN isTextSearchable INTEGER")
                db.execSQL("ALTER TABLE pdf_documents ADD COLUMN totalReadingSeconds INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE pdf_documents ADD COLUMN completedAt INTEGER")

                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `notes` (
                        `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        `documentId` INTEGER NOT NULL,
                        `pageIndex` INTEGER NOT NULL,
                        `excerpt` TEXT NOT NULL,
                        `content` TEXT NOT NULL,
                        `colorArgb` INTEGER NOT NULL,
                        `createdAt` INTEGER NOT NULL,
                        `updatedAt` INTEGER NOT NULL,
                        FOREIGN KEY(`documentId`) REFERENCES `pdf_documents`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE
                    )
                    """.trimIndent()
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_notes_documentId_pageIndex` ON `notes` (`documentId`, `pageIndex`)")

                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `reading_sessions` (
                        `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        `documentId` INTEGER NOT NULL,
                        `dateKey` TEXT NOT NULL,
                        `startedAt` INTEGER NOT NULL,
                        `durationSeconds` INTEGER NOT NULL,
                        `pagesRead` INTEGER NOT NULL,
                        FOREIGN KEY(`documentId`) REFERENCES `pdf_documents`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE
                    )
                    """.trimIndent()
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_reading_sessions_documentId` ON `reading_sessions` (`documentId`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_reading_sessions_dateKey` ON `reading_sessions` (`dateKey`)")
            }
        }

        val MIGRATIONS: Array<Migration> = arrayOf(MIGRATION_1_2)

        @Volatile
        private var INSTANCE: PdfReaderDatabase? = null

        fun getInstance(context: Context): PdfReaderDatabase {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    PdfReaderDatabase::class.java,
                    DATABASE_NAME
                )
                    .addMigrations(*MIGRATIONS)
                    .build()
                    .also { INSTANCE = it }
            }
        }
    }
}
