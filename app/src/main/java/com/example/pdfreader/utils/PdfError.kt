package com.example.pdfreader.utils

import com.tom_roush.pdfbox.pdmodel.encryption.InvalidPasswordException
import java.io.FileNotFoundException
import java.io.IOException
import java.util.concurrent.CancellationException

/**
 * Exhaustive domain error hierarchy for PDF operations, storage, rendering, and database access.
 */
sealed class PdfError(
    val userMessage: String,
    val recoveryAction: String,
    val cause: Throwable? = null
) {
    class FileNotFound(cause: Throwable? = null) : PdfError(
        userMessage = "This PDF file no longer exists on your device.",
        recoveryAction = "Re-import the PDF from storage or remove the stale entry.",
        cause = cause
    )

    class AccessDenied(cause: Throwable? = null) : PdfError(
        userMessage = "Permission to access this file was denied.",
        recoveryAction = "Select the PDF again using the Import button.",
        cause = cause
    )

    class InvalidFormat(details: String = "The selected file is not a valid PDF document.", cause: Throwable? = null) : PdfError(
        userMessage = details,
        recoveryAction = "Choose a valid .pdf file or convert images using PDF Tools.",
        cause = cause
    )

    class CorruptedPdf(cause: Throwable? = null) : PdfError(
        userMessage = "This PDF appears damaged or corrupted and cannot be read.",
        recoveryAction = "Try obtaining an undamaged copy of the file.",
        cause = cause
    )

    class EmptyPdf : PdfError(
        userMessage = "This PDF document contains zero pages.",
        recoveryAction = "Open a different document or add pages in PDF Tools."
    )

    class PasswordRequired(cause: Throwable? = null) : PdfError(
        userMessage = "This PDF is password-protected.",
        recoveryAction = "Enter the document password to unlock and view it.",
        cause = cause
    )

    class IncorrectPassword(cause: Throwable? = null) : PdfError(
        userMessage = "The password you entered is incorrect.",
        recoveryAction = "Double-check caps lock and enter the password again.",
        cause = cause
    )

    class UnsupportedEncryption(cause: Throwable? = null) : PdfError(
        userMessage = "This PDF uses an encryption scheme that is not supported.",
        recoveryAction = "Decrypt the document in its original authoring tool first.",
        cause = cause
    )

    class OutOfMemory(cause: Throwable? = null) : PdfError(
        userMessage = "Not enough device memory to process this large PDF page.",
        recoveryAction = "Clear the thumbnail cache in Settings or close other apps.",
        cause = cause
    )

    class StorageFull(cause: Throwable? = null) : PdfError(
        userMessage = "Your device storage is full.",
        recoveryAction = "Free up storage space and try saving again.",
        cause = cause
    )

    class RenderFailure(pageIndex: Int, cause: Throwable? = null) : PdfError(
        userMessage = "Unable to render page ${pageIndex + 1}.",
        recoveryAction = "Tap Retry or scroll to another page.",
        cause = cause
    )

    class ConversionFailure(details: String, cause: Throwable? = null) : PdfError(
        userMessage = details,
        recoveryAction = "Verify your input files and try again.",
        cause = cause
    )

    class SaveFailure(details: String = "Failed to save changes to the PDF.", cause: Throwable? = null) : PdfError(
        userMessage = details,
        recoveryAction = "Try 'Save as New PDF' or check available storage.",
        cause = cause
    )

    class DatabaseError(cause: Throwable? = null) : PdfError(
        userMessage = "A local library database error occurred.",
        recoveryAction = "Restart the app if this persists.",
        cause = cause
    )

    class UnsupportedFeature(details: String) : PdfError(
        userMessage = details,
        recoveryAction = "Use an alternative tool from the PDF Tools tab."
    )

    class Unknown(details: String = "An unexpected error occurred.", cause: Throwable? = null) : PdfError(
        userMessage = details,
        recoveryAction = "Please try again.",
        cause = cause
    )
}

fun Throwable.toPdfError(contextMessage: String = "Operation failed"): PdfError {
    if (this is CancellationException) throw this
    AppLogger.e("PdfError", "$contextMessage: ${this.javaClass.simpleName}", this)
    val msg = (message ?: "").lowercase()
    return when {
        this is InvalidPasswordException -> {
            if (msg.contains("incorrect") || msg.contains("wrong")) {
                PdfError.IncorrectPassword(this)
            } else {
                PdfError.PasswordRequired(this)
            }
        }
        this is SecurityException -> {
            if (msg.contains("password")) PdfError.PasswordRequired(this)
            else PdfError.AccessDenied(this)
        }
        this is FileNotFoundException -> PdfError.FileNotFound(this)
        this is OutOfMemoryError -> PdfError.OutOfMemory(this)
        this is IOException && (msg.contains("enospc") || msg.contains("no space")) -> PdfError.StorageFull(this)
        msg.contains("unsupported") && msg.contains("encrypt") -> PdfError.UnsupportedEncryption(this)
        msg.contains("missing root") || msg.contains("eof") || msg.contains("header doesn't contain") || msg.contains("corrupt") -> {
            PdfError.CorruptedPdf(this)
        }
        else -> PdfError.Unknown(message?.takeIf { it.isNotBlank() } ?: contextMessage, this)
    }
}
