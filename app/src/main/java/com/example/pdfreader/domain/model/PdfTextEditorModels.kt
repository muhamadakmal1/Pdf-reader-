package com.example.pdfreader.domain.model

import kotlinx.serialization.Serializable

/**
 * Exact rectangle in PDF user-space points (bottom-left origin: x increases right, y increases up).
 */
@Serializable
data class PdfPointRect(
    val x: Float,
    val y: Float,
    val width: Float,
    val height: Float,
    val baselineY: Float = y
)

@Serializable
enum class PdfFontFamilyChoice(val label: String) {
    SANS_UNICODE("Sans (Inter Unicode)"),
    DISPLAY_UNICODE("Modern (Plus Jakarta)"),
    MONO_UNICODE("Mono (JetBrains)"),
    HELVETICA("Helvetica"),
    TIMES("Times Serif"),
    COURIER("Courier")
}

@Serializable
enum class PdfTextStyleChoice(val label: String) {
    REGULAR("Regular"),
    BOLD("Bold"),
    ITALIC("Italic"),
    BOLD_ITALIC("Bold Italic")
}

@Serializable
enum class PdfTextAlignment(val label: String) {
    LEFT("Left"),
    CENTER("Center"),
    RIGHT("Right")
}

enum class PageEditabilityStatus(val label: String) {
    EDITABLE_TEXT("Editable PDF Text"),
    SCANNED_NEEDS_OCR("Scanned Page (OCR Required)"),
    EMPTY_PAGE("No Text Found")
}

/**
 * Represents an existing text line/block extracted directly from a PDF page (or via ML Kit OCR on scanned pages).
 */
data class EditableTextBlock(
    val id: String,
    val pageIndex: Int,
    val text: String,
    val normalizedBox: NormalizedRect,
    val pdfRect: PdfPointRect,
    val fontName: String,
    val fontSizePt: Float,
    val isBold: Boolean = false,
    val isItalic: Boolean = false,
    val isSubsetOrEmbeddedFont: Boolean = false,
    val isFromOcr: Boolean = false
)

/**
 * Page-level analysis distinguishing genuine editable vector PDF text from scanned/image pages.
 */
data class PageEditabilityInfo(
    val pageIndex: Int,
    val status: PageEditabilityStatus,
    val blocks: List<EditableTextBlock>,
    val hasFormXObjects: Boolean = false,
    val hasSubsetOrCustomFonts: Boolean = false,
    val pageWidthPt: Float = 595f,
    val pageHeightPt: Float = 842f,
    val note: String = ""
)

/**
 * Represents a genuine text edit operation targeting an existing PDF text block (replace, rewrite, delete, or insert).
 */
@Serializable
data class PdfTextEditOp(
    val id: String,
    val blockId: String,
    val pageIndex: Int,
    val originalText: String,
    val newText: String, // Empty string means genuine deletion of the original text block
    val normalizedBox: NormalizedRect,
    val pdfRect: PdfPointRect,
    val fontFamily: PdfFontFamilyChoice = PdfFontFamilyChoice.SANS_UNICODE,
    val fontStyle: PdfTextStyleChoice = PdfTextStyleChoice.REGULAR,
    val fontSizePt: Float = 12f,
    val colorArgb: Long = 0xFF1A1D24,
    val alignment: PdfTextAlignment = PdfTextAlignment.LEFT,
    val wrapWidthRatio: Float = 1.0f, // Relative to available column/page width
    val isFromOcr: Boolean = false,
    val isInsertion: Boolean = false,
    val ocrMaskColorArgb: Long = 0xFFFFFFFF
) {
    val isDeletion: Boolean get() = !isInsertion && newText.isBlank()
}

/**
 * Honest diagnostic report returned after saving a text-edited PDF and independently reopening it to verify.
 */
data class TextEditSaveReport(
    val outputFilePath: String,
    val outputFileName: String,
    val appliedEditsCount: Int,
    val removedOperatorCount: Int,
    val verifiedReopenedOk: Boolean,
    val verifiedPageCount: Int,
    val warnings: List<String> = emptyList(),
    val verificationSummary: String = ""
)
