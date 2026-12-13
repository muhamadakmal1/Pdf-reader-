package com.example.pdfreader.di

import android.content.Context
import com.example.pdfreader.data.database.PdfReaderDatabase
import com.example.pdfreader.data.repository.PdfLibraryRepository
import com.example.pdfreader.data.repository.UserPreferencesRepository
import com.example.pdfreader.pdf.annotation.PdfEditingEngine
import com.example.pdfreader.pdf.editing.PdfTextEditorEngine
import com.example.pdfreader.pdf.processing.PdfManipulationEngine
import com.example.pdfreader.pdf.renderer.PdfDocumentEngine
import com.example.pdfreader.pdf.renderer.PdfSearchEngine

/**
 * Clean constructor-injection dependency container for the application.
 */
class AppContainer(val appContext: Context) {
    val database: PdfReaderDatabase by lazy { PdfReaderDatabase.getInstance(appContext) }
    val preferencesRepository: UserPreferencesRepository by lazy { UserPreferencesRepository(appContext) }
    val documentEngine: PdfDocumentEngine by lazy { PdfDocumentEngine(appContext) }
    val searchEngine: PdfSearchEngine by lazy { PdfSearchEngine() }
    val editingEngine: PdfEditingEngine by lazy { PdfEditingEngine() }
    val textEditorEngine: PdfTextEditorEngine by lazy { PdfTextEditorEngine(appContext) }
    val manipulationEngine: PdfManipulationEngine by lazy { PdfManipulationEngine() }
    val libraryRepository: PdfLibraryRepository by lazy {
        PdfLibraryRepository(
            context = appContext,
            db = database,
            documentEngine = documentEngine,
            manipulationEngine = manipulationEngine,
            prefsRepository = preferencesRepository
        )
    }
}
