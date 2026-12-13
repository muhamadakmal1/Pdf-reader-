package com.example.pdfreader.presentation.reader

import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.pdfreader.data.database.entity.BookmarkEntity
import com.example.pdfreader.data.database.entity.NoteEntity
import com.example.pdfreader.data.database.entity.PdfDocumentEntity
import com.example.pdfreader.data.database.entity.SearchHistoryEntity
import com.example.pdfreader.data.repository.PdfLibraryRepository
import com.example.pdfreader.data.repository.UserPreferencesRepository
import com.example.pdfreader.domain.model.ActivityType
import com.example.pdfreader.domain.model.EditableTextBlock
import com.example.pdfreader.domain.model.EditorToolType
import com.example.pdfreader.domain.model.NormalizedPoint
import com.example.pdfreader.domain.model.PageEditabilityInfo
import com.example.pdfreader.domain.model.PageLayoutMode
import com.example.pdfreader.domain.model.PageTextResult
import com.example.pdfreader.domain.model.PageTurnSpeed
import com.example.pdfreader.domain.model.PdfAnnotationOp
import com.example.pdfreader.domain.model.PdfMetadata
import com.example.pdfreader.domain.model.PdfOutlineEntry
import com.example.pdfreader.domain.model.PdfTextEditOp
import com.example.pdfreader.domain.model.ReadingDirection
import com.example.pdfreader.domain.model.ReadingOrientation
import com.example.pdfreader.domain.model.ReadingTheme
import com.example.pdfreader.domain.model.SearchMatch
import com.example.pdfreader.domain.model.TextEditSaveReport
import com.example.pdfreader.domain.model.ZoomPreset
import com.example.pdfreader.pdf.annotation.PdfEditingEngine
import com.example.pdfreader.pdf.editing.PdfTextEditorEngine
import com.example.pdfreader.pdf.renderer.PdfDocumentEngine
import com.example.pdfreader.pdf.renderer.PdfOpenResult
import com.example.pdfreader.pdf.renderer.PdfSearchEngine
import com.example.pdfreader.pdf.renderer.PdfSession
import com.example.pdfreader.utils.AppLogger
import com.example.pdfreader.utils.FileUtils
import com.example.pdfreader.utils.PdfError
import com.example.pdfreader.utils.toPdfError
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID
import kotlin.math.hypot

data class ReaderUiState(
    val document: PdfDocumentEntity? = null,
    val session: PdfSession? = null,
    val isLoading: Boolean = true,
    val error: PdfError? = null,
    val requiresPassword: Boolean = false,
    val passwordError: String? = null,
    val currentPage: Int = 0,
    val totalPages: Int = 0,
    val layoutMode: PageLayoutMode = PageLayoutMode.PAGE_FLIP_3D,
    val readingDirection: ReadingDirection = ReadingDirection.LTR,
    val pageTurnSpeed: PageTurnSpeed = PageTurnSpeed.NORMAL,
    val pageCurlIntensity: Float = 0.85f,
    val zoomScale: Float = 1f,
    val readingTheme: ReadingTheme = ReadingTheme.ORIGINAL,
    val customCanvasBgHex: Long = 0L,
    val pageSpacingDp: Float = 12f,
    val readingMarginsDp: Float = 12f,
    val brightness: Float = -1f,
    val orientation: ReadingOrientation = ReadingOrientation.AUTO,
    val autoHideToolbar: Boolean = true,
    val keepScreenAwake: Boolean = true,
    val isFullScreen: Boolean = false,
    val bookmarks: List<BookmarkEntity> = emptyList(),
    val notes: List<NoteEntity> = emptyList(),
    val outline: List<PdfOutlineEntry> = emptyList(),
    val metadata: PdfMetadata? = null,
    val isDocumentScanned: Boolean = false,
    // Search & OCR
    val isSearchOpen: Boolean = false,
    val searchQuery: String = "",
    val caseSensitive: Boolean = false,
    val isSearching: Boolean = false,
    val searchMatches: List<SearchMatch> = emptyList(),
    val activeMatchIndex: Int = -1,
    val scannedPages: List<Int> = emptyList(),
    val searchHistory: List<SearchHistoryEntity> = emptyList(),
    val extractedPageText: PageTextResult? = null,
    val isRunningOcr: Boolean = false,
    // Annotations Overlay (always persisted locally in Room for read-only & writable PDFs)
    val isEditMode: Boolean = false,
    val activeTool: EditorToolType = EditorToolType.HIGHLIGHT,
    val activeColorArgb: Long = 0xFFE6B84C,
    val strokeWidth: Float = 4f,
    val annotations: List<PdfAnnotationOp> = emptyList(),
    val canUndo: Boolean = false,
    val canRedo: Boolean = false,
    val isSaving: Boolean = false,
    val documentVersion: Int = 0,
    // Optional existing text editing state kept intact for compatibility
    val isTextEditMode: Boolean = false,
    val isAnalyzingTextPage: Boolean = false,
    val pageEditabilityMap: Map<Int, PageEditabilityInfo> = emptyMap(),
    val selectedTextBlock: EditableTextBlock? = null,
    val textEdits: List<PdfTextEditOp> = emptyList(),
    val showLiveTextPreview: Boolean = true,
    val canUndoTextEdit: Boolean = false,
    val canRedoTextEdit: Boolean = false,
    val lastTextEditSaveReport: TextEditSaveReport? = null,
    val lastCreatedTextEditedDocId: Long? = null
)

class ReaderViewModel(
    private val appContext: Context,
    private val documentId: Long,
    private val libraryRepository: PdfLibraryRepository,
    private val preferencesRepository: UserPreferencesRepository,
    private val documentEngine: PdfDocumentEngine,
    private val searchEngine: PdfSearchEngine,
    private val editingEngine: PdfEditingEngine,
    private val textEditorEngine: PdfTextEditorEngine
) : ViewModel() {

    private val _uiState = MutableStateFlow(ReaderUiState())
    val uiState: StateFlow<ReaderUiState> = _uiState.asStateFlow()

    private val _messages = MutableSharedFlow<String>(extraBufferCapacity = 4)
    val messages = _messages.asSharedFlow()

    private val _shareImageEvent = MutableSharedFlow<File>(extraBufferCapacity = 2)
    val shareImageEvent = _shareImageEvent.asSharedFlow()

    private val undoStack = ArrayDeque<List<PdfAnnotationOp>>()
    private val redoStack = ArrayDeque<List<PdfAnnotationOp>>()
    private var activePassword: String? = null
    private var searchJob: Job? = null

    // Lifecycle-aware foreground reading analytics tracker (NEVER counts background time!)
    private var foregroundStartMillis: Long = 0L
    private val visitedPagesInSession = mutableSetOf<Int>()

    init {
        viewModelScope.launch {
            val prefs = preferencesRepository.preferencesFlow.first()
            _uiState.update {
                it.copy(
                    layoutMode = prefs.defaultPageLayout,
                    readingDirection = prefs.readingDirection,
                    pageTurnSpeed = prefs.pageTurnSpeed,
                    pageCurlIntensity = prefs.pageCurlIntensity,
                    zoomScale = prefs.defaultZoom.scaleFactor,
                    readingTheme = prefs.readingTheme,
                    customCanvasBgHex = prefs.customCanvasBgHex,
                    pageSpacingDp = prefs.pageSpacingDp,
                    readingMarginsDp = prefs.readingMarginsDp,
                    brightness = prefs.readingBrightness,
                    orientation = prefs.defaultOrientation,
                    autoHideToolbar = prefs.autoHideToolbar,
                    keepScreenAwake = prefs.keepScreenAwake
                )
            }
            loadDocument(password = null)
        }

        viewModelScope.launch {
            libraryRepository.observeBookmarks(documentId).collect { list ->
                _uiState.update { it.copy(bookmarks = list) }
            }
        }

        viewModelScope.launch {
            libraryRepository.observeNotes(documentId).collect { list ->
                _uiState.update { it.copy(notes = list) }
            }
        }

        viewModelScope.launch {
            libraryRepository.observeSearchHistory(documentId).collect { history ->
                _uiState.update { it.copy(searchHistory = history) }
            }
        }
    }

    private fun resolveSource(doc: PdfDocumentEntity): Pair<File?, Uri?> {
        return if (doc.isUriBacked) {
            val uri = doc.originalUri?.let { runCatching { Uri.parse(it) }.getOrNull() }
            null to uri
        } else {
            val f = File(doc.filePath)
            val fallbackUri = doc.originalUri?.let { runCatching { Uri.parse(it) }.getOrNull() }
            if (f.exists()) f to fallbackUri else null to fallbackUri
        }
    }

    fun loadDocument(password: String? = activePassword) {
        viewModelScope.launch {
            _uiState.update { it.copy(isLoading = true, error = null, passwordError = null) }
            val doc = libraryRepository.getDocumentById(documentId)
            if (doc == null) {
                _uiState.update { it.copy(isLoading = false, error = PdfError.FileNotFound()) }
                return@launch
            }
            val (file, contentUri) = resolveSource(doc)
            if (file == null && contentUri == null) {
                _uiState.update { it.copy(document = doc, isLoading = false, error = PdfError.FileNotFound()) }
                return@launch
            }

            _uiState.value.session?.close()

            when (val openRes = documentEngine.openDocumentSource(file, contentUri, password)) {
                is PdfOpenResult.Success -> {
                    activePassword = password
                    val session = openRes.session
                    val startPage = doc.lastPageRead.coerceIn(0, (session.pageCount - 1).coerceAtLeast(0))
                    val drafts = libraryRepository.loadDraftAnnotations(doc.id)
                    undoStack.clear()
                    redoStack.clear()
                    visitedPagesInSession.clear()
                    visitedPagesInSession.add(startPage)
                    if (foregroundStartMillis == 0L) {
                        foregroundStartMillis = System.currentTimeMillis()
                    }
                    _uiState.update {
                        it.copy(
                            document = doc.copy(pageCount = session.pageCount),
                            session = session,
                            isLoading = false,
                            error = null,
                            requiresPassword = false,
                            passwordError = null,
                            currentPage = startPage,
                            totalPages = session.pageCount,
                            annotations = drafts,
                            canUndo = false,
                            canRedo = false,
                            isDocumentScanned = doc.isTextSearchable == false,
                            documentVersion = it.documentVersion + 1
                        )
                    }
                    libraryRepository.recordDocumentOpened(doc.copy(pageCount = session.pageCount))
                    libraryRepository.updateReadingProgress(doc.id, startPage, session.pageCount)
                    loadMetadataAndOutline(file, contentUri, password, doc.id)
                }

                is PdfOpenResult.Failure -> {
                    when (openRes.error) {
                        is PdfError.PasswordRequired -> {
                            _uiState.update {
                                it.copy(
                                    document = doc,
                                    isLoading = false,
                                    requiresPassword = true,
                                    passwordError = null,
                                    error = null
                                )
                            }
                        }
                        is PdfError.IncorrectPassword -> {
                            _uiState.update {
                                it.copy(
                                    document = doc,
                                    isLoading = false,
                                    requiresPassword = true,
                                    passwordError = openRes.error.userMessage,
                                    error = null
                                )
                            }
                        }
                        else -> {
                            _uiState.update {
                                it.copy(
                                    document = doc,
                                    isLoading = false,
                                    requiresPassword = false,
                                    error = openRes.error
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    fun relinkMissingDocument(newUri: Uri) {
        viewModelScope.launch {
            libraryRepository.relinkDocumentToUri(documentId, newUri)
                .onSuccess {
                    _messages.tryEmit("Relinked PDF successfully")
                    loadDocument(password = null)
                }
                .onFailure { err ->
                    _messages.tryEmit(err.toPdfError("Could not relink PDF").userMessage)
                }
        }
    }

    private fun loadMetadataAndOutline(file: File?, contentUri: Uri?, password: String?, docId: Long) {
        viewModelScope.launch {
            documentEngine.readMetadata(file, password, contentUri).onSuccess { meta ->
                _uiState.update {
                    it.copy(
                        metadata = meta,
                        isDocumentScanned = meta.isTextSearchable == false
                    )
                }
                meta.isTextSearchable?.let { searchable ->
                    libraryRepository.updateSearchableStatus(docId, searchable)
                }
            }
        }
        viewModelScope.launch {
            documentEngine.readDocumentOutline(file, contentUri, password).onSuccess { entries ->
                _uiState.update { it.copy(outline = entries) }
            }
        }
    }

    // --- Foreground-Only Reading Time Tracking ---

    fun onReaderResumed() {
        if (_uiState.value.session != null && foregroundStartMillis == 0L) {
            foregroundStartMillis = System.currentTimeMillis()
        }
    }

    fun onReaderPaused() {
        flushActiveReadingSession()
    }

    private fun flushActiveReadingSession() {
        val start = foregroundStartMillis
        if (start <= 0L) return
        foregroundStartMillis = 0L
        val elapsedSeconds = ((System.currentTimeMillis() - start) / 1000L).coerceAtLeast(0L)
        val pagesCount = visitedPagesInSession.size
        visitedPagesInSession.clear()
        val currentPage = _uiState.value.currentPage
        visitedPagesInSession.add(currentPage)

        if (elapsedSeconds >= 2L || pagesCount > 1) {
            val docId = _uiState.value.document?.id ?: documentId
            viewModelScope.launch(NonCancellable) {
                libraryRepository.recordReadingSession(
                    documentId = docId,
                    durationSeconds = elapsedSeconds,
                    pagesRead = pagesCount.coerceAtLeast(1)
                )
            }
        }
    }

    // --- Page Navigation & Reading Controls ---

    fun onPageChanged(pageIndex: Int) {
        val state = _uiState.value
        val clamped = pageIndex.coerceIn(0, (state.totalPages - 1).coerceAtLeast(0))
        if (clamped == state.currentPage) return
        visitedPagesInSession.add(clamped)
        _uiState.update { it.copy(currentPage = clamped) }
        val doc = state.document ?: return
        if (state.totalPages > 0) {
            viewModelScope.launch {
                libraryRepository.updateReadingProgress(doc.id, clamped, state.totalPages)
            }
        }
    }

    fun nextPage() {
        val step = if (_uiState.value.layoutMode == PageLayoutMode.CLASSIC_BOOK) 2 else 1
        onPageChanged(_uiState.value.currentPage + step)
    }

    fun previousPage() {
        val step = if (_uiState.value.layoutMode == PageLayoutMode.CLASSIC_BOOK) 2 else 1
        onPageChanged(_uiState.value.currentPage - step)
    }

    fun toggleFullScreen() {
        if (_uiState.value.isEditMode) return
        _uiState.update { it.copy(isFullScreen = !it.isFullScreen) }
    }

    fun setFullScreen(fullScreen: Boolean) {
        if (_uiState.value.isEditMode && fullScreen) return
        _uiState.update { it.copy(isFullScreen = fullScreen) }
    }

    fun setLayoutMode(mode: PageLayoutMode) {
        _uiState.update { it.copy(layoutMode = mode) }
    }

    fun setReadingDirection(direction: ReadingDirection) {
        _uiState.update { it.copy(readingDirection = direction) }
        viewModelScope.launch { preferencesRepository.setReadingDirection(direction) }
    }

    fun setPageTurnSpeed(speed: PageTurnSpeed) {
        _uiState.update { it.copy(pageTurnSpeed = speed) }
        viewModelScope.launch { preferencesRepository.setPageTurnSpeed(speed) }
    }

    fun setPageCurlIntensity(intensity: Float) {
        val clamped = intensity.coerceIn(0.35f, 1.0f)
        _uiState.update { it.copy(pageCurlIntensity = clamped) }
        viewModelScope.launch { preferencesRepository.setPageCurlIntensity(clamped) }
    }

    fun setZoomScale(scale: Float) {
        _uiState.update { it.copy(zoomScale = scale.coerceIn(0.65f, 3.5f)) }
    }

    fun applyZoomPreset(preset: ZoomPreset) = setZoomScale(preset.scaleFactor)
    fun zoomIn() = setZoomScale(_uiState.value.zoomScale + 0.25f)
    fun zoomOut() = setZoomScale(_uiState.value.zoomScale - 0.25f)

    fun setReadingTheme(theme: ReadingTheme) {
        _uiState.update { it.copy(readingTheme = theme, customCanvasBgHex = 0L) }
        viewModelScope.launch {
            preferencesRepository.setReadingTheme(theme)
            preferencesRepository.setCustomCanvasBgHex(0L)
        }
    }

    fun setCustomCanvasBgHex(argb: Long) {
        _uiState.update { it.copy(customCanvasBgHex = argb) }
        viewModelScope.launch { preferencesRepository.setCustomCanvasBgHex(argb) }
    }

    fun setPageSpacingDp(dp: Float) {
        val clamped = dp.coerceIn(0f, 36f)
        _uiState.update { it.copy(pageSpacingDp = clamped) }
        viewModelScope.launch { preferencesRepository.setPageSpacingDp(clamped) }
    }

    fun setReadingMarginsDp(dp: Float) {
        val clamped = dp.coerceIn(0f, 36f)
        _uiState.update { it.copy(readingMarginsDp = clamped) }
        viewModelScope.launch { preferencesRepository.setReadingMarginsDp(clamped) }
    }

    fun setBrightness(value: Float) {
        _uiState.update { it.copy(brightness = value) }
        viewModelScope.launch { preferencesRepository.setReadingBrightness(value) }
    }

    fun setOrientation(orientation: ReadingOrientation) {
        _uiState.update { it.copy(orientation = orientation) }
        viewModelScope.launch { preferencesRepository.setDefaultOrientation(orientation) }
    }

    fun setAutoHideToolbar(enabled: Boolean) {
        _uiState.update { it.copy(autoHideToolbar = enabled) }
        viewModelScope.launch { preferencesRepository.setAutoHideToolbar(enabled) }
    }

    fun setKeepScreenAwake(enabled: Boolean) {
        _uiState.update { it.copy(keepScreenAwake = enabled) }
        viewModelScope.launch { preferencesRepository.setKeepScreenAwake(enabled) }
    }

    fun toggleFavorite() {
        val doc = _uiState.value.document ?: return
        viewModelScope.launch {
            libraryRepository.toggleFavorite(doc.id, doc.isFavorite)
            _uiState.update { it.copy(document = doc.copy(isFavorite = !doc.isFavorite)) }
        }
    }

    // --- Bookmarks & Personal Notes ---

    fun toggleBookmarkForCurrentPage(customLabel: String? = null) {
        val doc = _uiState.value.document ?: return
        val page = _uiState.value.currentPage
        viewModelScope.launch {
            val added = libraryRepository.toggleBookmark(doc.id, doc.displayName, page, customLabel)
            _messages.tryEmit(if (added) "Bookmarked page ${page + 1}" else "Removed bookmark on page ${page + 1}")
        }
    }

    fun deleteBookmark(bookmarkId: Long) {
        viewModelScope.launch { libraryRepository.deleteBookmark(bookmarkId) }
    }

    fun savePersonalNote(
        content: String,
        excerpt: String = "",
        pageIndex: Int = _uiState.value.currentPage,
        colorArgb: Long = 0xFFC59A4B,
        existingId: Long = 0L
    ) {
        val doc = _uiState.value.document ?: return
        if (content.isBlank()) return
        viewModelScope.launch {
            libraryRepository.addOrUpdateNote(
                documentId = doc.id,
                documentName = doc.displayName,
                pageIndex = pageIndex,
                content = content,
                excerpt = excerpt,
                colorArgb = colorArgb,
                existingId = existingId
            )
            _messages.tryEmit(if (existingId == 0L) "Saved note for page ${pageIndex + 1}" else "Updated note")
        }
    }

    fun deletePersonalNote(noteId: Long) {
        viewModelScope.launch {
            libraryRepository.deleteNote(noteId)
            _messages.tryEmit("Note deleted")
        }
    }

    // --- Search & On-Device OCR ---

    fun setSearchOpen(open: Boolean) {
        _uiState.update {
            it.copy(
                isSearchOpen = open,
                isFullScreen = if (open) false else it.isFullScreen,
                searchMatches = if (!open) emptyList() else it.searchMatches,
                activeMatchIndex = if (!open) -1 else it.activeMatchIndex
            )
        }
    }

    fun setSearchQuery(query: String) {
        _uiState.update { it.copy(searchQuery = query) }
    }

    fun toggleCaseSensitive() {
        val next = !_uiState.value.caseSensitive
        _uiState.update { it.copy(caseSensitive = next) }
        if (_uiState.value.searchQuery.isNotBlank()) performSearch(_uiState.value.searchQuery)
    }

    fun performSearch(query: String = _uiState.value.searchQuery) {
        val doc = _uiState.value.document ?: return
        val trimmed = query.trim()
        _uiState.update { it.copy(searchQuery = query) }
        if (trimmed.isEmpty()) {
            _uiState.update { it.copy(searchMatches = emptyList(), activeMatchIndex = -1, scannedPages = emptyList()) }
            return
        }
        val (file, contentUri) = resolveSource(doc)
        searchJob?.cancel()
        searchJob = viewModelScope.launch {
            _uiState.update { it.copy(isSearching = true) }
            libraryRepository.addSearchHistory(trimmed, doc.id)
            val result = searchEngine.searchDocumentSource(
                context = appContext,
                file = file,
                contentUri = contentUri,
                query = trimmed,
                caseSensitive = _uiState.value.caseSensitive,
                password = activePassword
            )
            result.onSuccess { res ->
                val firstIdx = if (res.matches.isNotEmpty()) 0 else -1
                _uiState.update {
                    it.copy(
                        isSearching = false,
                        searchMatches = res.matches,
                        activeMatchIndex = firstIdx,
                        scannedPages = res.scannedPageIndices,
                        isDocumentScanned = res.scannedPageIndices.size == it.totalPages && it.totalPages > 0
                    )
                }
                if (firstIdx >= 0) {
                    onPageChanged(res.matches[0].pageIndex)
                } else if (res.scannedPageIndices.isNotEmpty()) {
                    _messages.tryEmit("Scanned image page detected. Tap 'Run OCR' to scan text.")
                }
            }.onFailure { err ->
                _uiState.update { it.copy(isSearching = false) }
                _messages.tryEmit(err.toPdfError("Search failed").userMessage)
            }
        }
    }

    fun nextSearchMatch() {
        val matches = _uiState.value.searchMatches
        if (matches.isEmpty()) return
        val next = (_uiState.value.activeMatchIndex + 1) % matches.size
        _uiState.update { it.copy(activeMatchIndex = next) }
        onPageChanged(matches[next].pageIndex)
    }

    fun previousSearchMatch() {
        val matches = _uiState.value.searchMatches
        if (matches.isEmpty()) return
        val prev = if (_uiState.value.activeMatchIndex <= 0) matches.lastIndex else _uiState.value.activeMatchIndex - 1
        _uiState.update { it.copy(activeMatchIndex = prev) }
        onPageChanged(matches[prev].pageIndex)
    }

    fun selectSearchMatch(index: Int) {
        val matches = _uiState.value.searchMatches
        if (index !in matches.indices) return
        _uiState.update { it.copy(activeMatchIndex = index) }
        onPageChanged(matches[index].pageIndex)
    }

    fun extractCurrentPageText() {
        val doc = _uiState.value.document ?: return
        val page = _uiState.value.currentPage
        val (file, contentUri) = resolveSource(doc)
        viewModelScope.launch {
            searchEngine.extractPageTextSource(appContext, file, contentUri, page, activePassword)
                .onSuccess { res -> _uiState.update { it.copy(extractedPageText = res) } }
                .onFailure { err -> _messages.tryEmit(err.toPdfError("Text extraction failed").userMessage) }
        }
    }

    fun dismissExtractedText() {
        _uiState.update { it.copy(extractedPageText = null) }
    }

    fun runOnDeviceOcrForCurrentPage() {
        val session = _uiState.value.session ?: return
        val page = _uiState.value.currentPage
        val query = _uiState.value.searchQuery
        val caseSens = _uiState.value.caseSensitive
        viewModelScope.launch {
            _uiState.update { it.copy(isRunningOcr = true) }
            val renderRes = session.renderPage(page, 1400)
            renderRes.onSuccess { bmp ->
                searchEngine.recognizeTextWithOcr(bmp, page, query.takeIf { it.isNotBlank() }, caseSens)
                    .onSuccess { (pageText, ocrMatches) ->
                        val existingNonOcr = _uiState.value.searchMatches.filterNot { it.pageIndex == page && it.isFromOcr }
                        val combined = existingNonOcr + ocrMatches
                        _uiState.update {
                            it.copy(
                                isRunningOcr = false,
                                extractedPageText = pageText,
                                searchMatches = combined,
                                activeMatchIndex = if (ocrMatches.isNotEmpty()) existingNonOcr.size else it.activeMatchIndex
                            )
                        }
                        _messages.tryEmit(
                            if (pageText.text.isNotBlank()) "On-device OCR recognized text on page ${page + 1}"
                            else "OCR found no readable text on page ${page + 1}"
                        )
                    }
                    .onFailure { err ->
                        _uiState.update { it.copy(isRunningOcr = false) }
                        _messages.tryEmit("OCR failed: ${err.message ?: "Unavailable"}")
                    }
            }.onFailure {
                _uiState.update { it.copy(isRunningOcr = false) }
                _messages.tryEmit("Could not render page for OCR")
            }
        }
    }

    // --- Annotations Overlay Layer (Highlights, Underlines, Drawing, Sticky Notes) ---

    fun setEditMode(enabled: Boolean) {
        _uiState.update {
            it.copy(
                isEditMode = enabled,
                isFullScreen = if (enabled) false else it.isFullScreen
            )
        }
    }

    fun selectEditorTool(tool: EditorToolType) {
        val defaultColor = when (tool) {
            EditorToolType.HIGHLIGHT -> 0xFFE6B84C
            EditorToolType.UNDERLINE -> 0xFF7A4B2A
            EditorToolType.STRIKETHROUGH -> 0xFFB33A3A
            EditorToolType.STICKY_NOTE -> 0xFFF3D27A
            else -> _uiState.value.activeColorArgb
        }
        _uiState.update { it.copy(activeTool = tool, activeColorArgb = defaultColor) }
    }

    fun setActiveColor(colorArgb: Long) {
        _uiState.update { it.copy(activeColorArgb = colorArgb) }
    }

    fun setStrokeWidth(width: Float) {
        _uiState.update { it.copy(strokeWidth = width.coerceIn(1.5f, 16f)) }
    }

    fun addAnnotation(op: PdfAnnotationOp) {
        val current = _uiState.value.annotations
        undoStack.addLast(current)
        if (undoStack.size > 40) undoStack.removeFirst()
        redoStack.clear()
        val updated = current + op
        _uiState.update {
            it.copy(
                annotations = updated,
                canUndo = undoStack.isNotEmpty(),
                canRedo = false
            )
        }
        persistAnnotationsOverlay(updated)
    }

    fun eraseAt(pageIndex: Int, nx: Float, ny: Float) {
        val current = _uiState.value.annotations
        val hit = current.lastOrNull { op ->
            if (op.pageIndex != pageIndex && !op.applyToAllPages) return@lastOrNull false
            val nearPoints = op.points.any { pt -> hypot(pt.x - nx, pt.y - ny) < 0.055f }
            val nearBox = nx in (minOf(op.startX, op.endX) - 0.05f)..(maxOf(op.startX, op.endX) + 0.05f) &&
                ny in (minOf(op.startY, op.endY) - 0.05f)..(maxOf(op.startY, op.endY) + 0.05f)
            nearPoints || nearBox
        } ?: return

        undoStack.addLast(current)
        redoStack.clear()
        val updated = current.filterNot { it.id == hit.id }
        _uiState.update {
            it.copy(
                annotations = updated,
                canUndo = undoStack.isNotEmpty(),
                canRedo = false
            )
        }
        persistAnnotationsOverlay(updated)
    }

    fun undo() {
        if (undoStack.isEmpty()) return
        val current = _uiState.value.annotations
        val previous = undoStack.removeLast()
        redoStack.addLast(current)
        _uiState.update {
            it.copy(
                annotations = previous,
                canUndo = undoStack.isNotEmpty(),
                canRedo = redoStack.isNotEmpty()
            )
        }
        persistAnnotationsOverlay(previous)
    }

    fun redo() {
        if (redoStack.isEmpty()) return
        val current = _uiState.value.annotations
        val restored = redoStack.removeLast()
        undoStack.addLast(current)
        _uiState.update {
            it.copy(
                annotations = restored,
                canUndo = undoStack.isNotEmpty(),
                canRedo = redoStack.isNotEmpty()
            )
        }
        persistAnnotationsOverlay(restored)
    }

    private fun persistAnnotationsOverlay(ops: List<PdfAnnotationOp>) {
        val docId = _uiState.value.document?.id ?: return
        viewModelScope.launch {
            libraryRepository.saveDraftAnnotations(docId, ops)
        }
    }

    fun saveFlattenedAnnotatedCopy(customNewName: String? = null) {
        val doc = _uiState.value.document ?: return
        val ops = _uiState.value.annotations
        if (ops.isEmpty()) {
            _messages.tryEmit("No annotations to flatten")
            return
        }
        viewModelScope.launch {
            _uiState.update { it.copy(isSaving = true) }
            val tempSource = if (doc.isUriBacked) {
                val uri = doc.originalUri?.let { Uri.parse(it) }
                if (uri != null) {
                    val tmp = File(FileUtils.sharedCacheDir(appContext), "src_${System.currentTimeMillis()}.pdf")
                    withContext(Dispatchers.IO) { FileUtils.copyUriToFile(appContext, uri, tmp) }
                    tmp
                } else null
            } else {
                File(doc.filePath)
            }

            if (tempSource == null || !tempSource.exists()) {
                _uiState.update { it.copy(isSaving = false) }
                _messages.tryEmit("Source PDF unavailable")
                return@launch
            }

            val base = customNewName?.takeIf { it.isNotBlank() }
                ?: "${FileUtils.cleanBookTitle(doc.displayName)}_annotated.pdf"
            val targetFile = FileUtils.uniqueFile(FileUtils.pdfStorageDir(appContext), FileUtils.sanitizeFileName(base))

            val result = editingEngine.applyEditsAndSave(tempSource, targetFile, ops, activePassword)
            if (doc.isUriBacked) runCatching { tempSource.delete() }

            result.onSuccess { savedFile ->
                val created = libraryRepository.registerLocalPdfFile(
                    file = savedFile,
                    displayName = savedFile.name,
                    folderId = doc.folderId,
                    activityType = ActivityType.EDITED,
                    details = "Saved copy with ${ops.size} annotations"
                )
                _uiState.update { it.copy(isSaving = false, isEditMode = false) }
                _messages.tryEmit("Saved annotated copy: ${created.displayName}")
            }.onFailure { err ->
                _uiState.update { it.copy(isSaving = false) }
                _messages.tryEmit(err.toPdfError("Save failed").userMessage)
            }
        }
    }

    fun shareCurrentPageAsImage() {
        val session = _uiState.value.session ?: return
        val page = _uiState.value.currentPage
        viewModelScope.launch {
            session.renderPage(page, 1440).onSuccess { bmp ->
                withContext(Dispatchers.IO) {
                    try {
                        val outFile = File(FileUtils.sharedCacheDir(appContext), "page_${page + 1}_${System.currentTimeMillis()}.png")
                        FileOutputStream(outFile).use { out -> bmp.compress(Bitmap.CompressFormat.PNG, 100, out) }
                        _shareImageEvent.tryEmit(outFile)
                    } catch (e: Throwable) {
                        _messages.tryEmit(e.toPdfError("Could not export page image").userMessage)
                    }
                }
            }.onFailure {
                _messages.tryEmit("Failed rendering page image")
            }
        }
    }

    override fun onCleared() {
        flushActiveReadingSession()
        super.onCleared()
        _uiState.value.session?.close()
    }

    class Factory(
        private val appContext: Context,
        private val documentId: Long,
        private val libraryRepository: PdfLibraryRepository,
        private val preferencesRepository: UserPreferencesRepository,
        private val documentEngine: PdfDocumentEngine,
        private val searchEngine: PdfSearchEngine,
        private val editingEngine: PdfEditingEngine,
        private val textEditorEngine: PdfTextEditorEngine
    ) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            return ReaderViewModel(
                appContext,
                documentId,
                libraryRepository,
                preferencesRepository,
                documentEngine,
                searchEngine,
                editingEngine,
                textEditorEngine
            ) as T
        }
    }
}
