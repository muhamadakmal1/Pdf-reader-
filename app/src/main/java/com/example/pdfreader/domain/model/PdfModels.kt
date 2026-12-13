package com.example.pdfreader.domain.model

import kotlinx.serialization.Serializable

enum class ThemeMode(val label: String) {
    SYSTEM("System Default"),
    LIGHT("Warm Ivory Light"),
    DARK("Espresso Dark")
}

enum class PageLayoutMode(val label: String, val subtitle: String) {
    PAGE_FLIP_3D("3D Page Flip", "Realistic physical page-curl transition"),
    CLASSIC_BOOK("Classic Book", "Two-page open book spread with center spine"),
    SINGLE_PAGE("Single Page", "Focused single PDF page view"),
    CONTINUOUS_VERTICAL("Continuous Scroll", "Smooth vertical page-by-page flow"),
    HORIZONTAL_SWIPE("Horizontal Swipe", "Fluid horizontal page swiping")
}

enum class ReadingDirection(val label: String) {
    LTR("Left to Right"),
    RTL("Right to Left")
}

enum class PageTurnSpeed(val label: String, val durationMs: Int) {
    FAST("Brisk", 240),
    NORMAL("Natural", 380),
    RELAXED("Leisurely", 540)
}

enum class ZoomPreset(val label: String, val scaleFactor: Float) {
    FIT_WIDTH("Fit to Width", 1.0f),
    FIT_PAGE("Fit to Page", 0.90f),
    ACTUAL_SIZE("Actual Size", 1.35f)
}

enum class ReadingTheme(val label: String, val canvasColorHex: Long, val isDark: Boolean) {
    ORIGINAL("Original", 0xFFEFECE6, false),
    WARM_PAPER("Warm Paper", 0xFFF5EFE3, false),
    CREAM_PAPER("Cream Paper", 0xFFF2E8D5, false),
    SEPIA("Sepia", 0xFFE8D8BC, false),
    NIGHT("Night Mode", 0xFF0E0D0C, true),
    DARK("Dark Mode", 0xFF1D1A17, true),
    HIGH_CONTRAST("High Contrast", 0xFF000000, true)
}

enum class ReadingOrientation(val label: String) {
    AUTO("Auto Rotate"),
    PORTRAIT("Lock Portrait"),
    LANDSCAPE("Lock Landscape")
}

enum class SortOption(val label: String) {
    DATE_OPENED("Last Opened"),
    DATE_ADDED("Recently Added"),
    NAME("Title"),
    AUTHOR("Author"),
    PROGRESS("Reading Progress"),
    DATE_MODIFIED("Modified Date"),
    SIZE("File Size")
}

enum class SortDirection {
    ASCENDING,
    DESCENDING
}

enum class ViewStyle {
    GRID,
    LIST
}

enum class ActivityType(val label: String) {
    OPENED("Opened"),
    IMPORTED("Imported"),
    EDITED("Edited"),
    CREATED("Created"),
    CONVERTED("Converted"),
    RENAMED("Renamed"),
    BOOKMARKED("Bookmarked"),
    NOTED("Added Note"),
    PRINTED("Printed"),
    COMPLETED("Completed")
}

data class UserPreferences(
    val themeMode: ThemeMode = ThemeMode.SYSTEM,
    val defaultPageLayout: PageLayoutMode = PageLayoutMode.PAGE_FLIP_3D,
    val defaultZoom: ZoomPreset = ZoomPreset.FIT_WIDTH,
    val defaultOrientation: ReadingOrientation = ReadingOrientation.AUTO,
    val readingTheme: ReadingTheme = ReadingTheme.ORIGINAL,
    val readingDirection: ReadingDirection = ReadingDirection.LTR,
    val pageTurnSpeed: PageTurnSpeed = PageTurnSpeed.NORMAL,
    val pageCurlIntensity: Float = 0.85f,
    val readingBrightness: Float = -1f, // -1f = system brightness, 0.1f..1f = custom
    val autoHideToolbar: Boolean = true,
    val keepScreenAwake: Boolean = true,
    val pageSpacingDp: Float = 12f,
    val readingMarginsDp: Float = 12f,
    val customCanvasBgHex: Long = 0L, // 0L = use theme default
    val autoSaveEnabled: Boolean = true,
    val languageCode: String = "en",
    val showZoomControlsInToolbar: Boolean = true,
    val showQuickEditInToolbar: Boolean = true,
    val showReadingProgressBar: Boolean = true,
    val sampleGuideSeeded: Boolean = false
)

data class PdfOutlineEntry(
    val title: String,
    val pageIndex: Int,
    val level: Int = 0
)

data class PdfMetadata(
    val title: String,
    val author: String,
    val subject: String,
    val keywords: String,
    val creator: String,
    val producer: String,
    val pageCount: Int,
    val pdfVersion: String,
    val fileSizeBytes: Long,
    val isEncrypted: Boolean,
    val isTextSearchable: Boolean? = null,
    val creationDate: String,
    val modificationDate: String
)

@Serializable
data class NormalizedRect(
    val left: Float,
    val top: Float,
    val right: Float,
    val bottom: Float
)

data class SearchMatch(
    val pageIndex: Int,
    val matchIndexInDoc: Int,
    val snippet: String,
    val matchedText: String,
    val isFromOcr: Boolean = false,
    val boundingBox: NormalizedRect? = null
)

data class PageTextResult(
    val pageIndex: Int,
    val text: String,
    val isFromOcr: Boolean,
    val isLikelyScanned: Boolean
)

@Serializable
data class NormalizedPoint(val x: Float, val y: Float)

@Serializable
enum class EditorToolType(val label: String) {
    NONE("Read"),
    PEN("Draw"),
    PENCIL("Pencil"),
    HIGHLIGHT("Highlight"),
    UNDERLINE("Underline"),
    STRIKETHROUGH("Strike"),
    ERASER("Eraser"),
    TEXT_BOX("Add Text"),
    STICKY_NOTE("Note Pin"),
    SHAPE_RECT("Rectangle"),
    SHAPE_CIRCLE("Circle"),
    SHAPE_LINE("Line"),
    SHAPE_ARROW("Arrow"),
    SIGNATURE("Signature"),
    IMAGE("Image"),
    DATE_STAMP("Date/Time"),
    PAGE_NUMBERS("Page #"),
    WATERMARK("Watermark"),
    CROP("Crop")
}

/**
 * Serializable annotation operation applied to a PDF page overlay.
 * Coordinates are normalized in [0f..1f] relative to the page dimensions (top-left origin).
 */
@Serializable
data class PdfAnnotationOp(
    val id: String,
    val pageIndex: Int,
    val toolType: EditorToolType,
    val colorArgb: Long,
    val strokeWidth: Float = 4f,
    val alpha: Float = 1f,
    val points: List<NormalizedPoint> = emptyList(),
    val startX: Float = 0f,
    val startY: Float = 0f,
    val endX: Float = 0f,
    val endY: Float = 0f,
    val text: String = "",
    val fontSizeSp: Float = 16f,
    val imagePath: String? = null,
    val applyToAllPages: Boolean = false,
    val createdAt: Long = System.currentTimeMillis()
)

data class DailyReadingStat(
    val dateKey: String,
    val dayLabel: String,
    val durationSeconds: Long,
    val pagesRead: Int
)

data class ReadingAnalyticsSummary(
    val totalBooks: Int = 0,
    val booksCompleted: Int = 0,
    val currentlyReading: Int = 0,
    val totalReadingSeconds: Long = 0L,
    val pagesReadToday: Int = 0,
    val readingSecondsToday: Long = 0L,
    val currentStreakDays: Int = 0,
    val weeklyActivity: List<DailyReadingStat> = emptyList()
)

// Backup & Restore Metadata Payload (SAF JSON export/import)
@Serializable
data class BookFlowBackupPayload(
    val version: Int = 1,
    val exportedAt: Long = System.currentTimeMillis(),
    val collections: List<BackupCollection> = emptyList(),
    val books: List<BackupBook> = emptyList(),
    val bookmarks: List<BackupBookmark> = emptyList(),
    val notes: List<BackupNote> = emptyList(),
    val annotations: List<BackupAnnotation> = emptyList(),
    val readingSessions: List<BackupReadingSession> = emptyList()
)

@Serializable
data class BackupCollection(
    val name: String,
    val colorHex: Long
)

@Serializable
data class BackupBook(
    val displayName: String,
    val author: String = "",
    val filePath: String,
    val sourceUri: String? = null,
    val collectionName: String? = null,
    val pageCount: Int = 0,
    val lastPageRead: Int = 0,
    val readingProgress: Float = 0f,
    val isFavorite: Boolean = false,
    val totalReadingSeconds: Long = 0L,
    val lastOpenedAt: Long = 0L
)

@Serializable
data class BackupBookmark(
    val bookFilePath: String,
    val pageIndex: Int,
    val label: String,
    val createdAt: Long
)

@Serializable
data class BackupNote(
    val bookFilePath: String,
    val pageIndex: Int,
    val excerpt: String,
    val content: String,
    val colorArgb: Long,
    val createdAt: Long
)

@Serializable
data class BackupAnnotation(
    val id: String,
    val bookFilePath: String,
    val pageIndex: Int,
    val toolType: String,
    val payloadJson: String,
    val createdAt: Long
)

@Serializable
data class BackupReadingSession(
    val bookFilePath: String,
    val dateKey: String,
    val startedAt: Long,
    val durationSeconds: Long,
    val pagesRead: Int
)
