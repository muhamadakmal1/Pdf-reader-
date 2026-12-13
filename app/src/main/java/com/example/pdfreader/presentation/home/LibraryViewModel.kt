package com.example.pdfreader.presentation.home

import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.pdfreader.data.database.entity.ActivityLogEntity
import com.example.pdfreader.data.database.entity.BookmarkEntity
import com.example.pdfreader.data.database.entity.FolderEntity
import com.example.pdfreader.data.database.entity.NoteEntity
import com.example.pdfreader.data.database.entity.PdfDocumentEntity
import com.example.pdfreader.data.repository.PdfLibraryRepository
import com.example.pdfreader.domain.model.ReadingAnalyticsSummary
import com.example.pdfreader.domain.model.SortDirection
import com.example.pdfreader.domain.model.SortOption
import com.example.pdfreader.domain.model.ViewStyle
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

data class LibraryUiState(
    val allDocuments: List<PdfDocumentEntity> = emptyList(),
    val recentDocuments: List<PdfDocumentEntity> = emptyList(),
    val recentlyAddedDocuments: List<PdfDocumentEntity> = emptyList(),
    val favoriteDocuments: List<PdfDocumentEntity> = emptyList(),
    val trashDocuments: List<PdfDocumentEntity> = emptyList(),
    val folders: List<FolderEntity> = emptyList(),
    val recentActivity: List<ActivityLogEntity> = emptyList(),
    val allBookmarks: List<BookmarkEntity> = emptyList(),
    val allNotes: List<NoteEntity> = emptyList(),
    val analytics: ReadingAnalyticsSummary = ReadingAnalyticsSummary(),
    val missingDocumentIds: Set<Long> = emptySet(),
    val currentFolderId: Long? = null,
    val searchQuery: String = "",
    val sortOption: SortOption = SortOption.DATE_OPENED,
    val sortDirection: SortDirection = SortDirection.DESCENDING,
    val viewStyle: ViewStyle = ViewStyle.GRID,
    val favoritesOnlyFilter: Boolean = false,
    val selectedIds: Set<Long> = emptySet(),
    val isImporting: Boolean = false
) {
    val isSelectionMode: Boolean get() = selectedIds.isNotEmpty()
    val continueReadingBook: PdfDocumentEntity?
        get() = recentDocuments.firstOrNull { it.readingProgress < 0.99f }
            ?: recentDocuments.firstOrNull()
            ?: allDocuments.firstOrNull()
}

private data class FilterAndUiControls(
    val currentFolderId: Long? = null,
    val searchQuery: String = "",
    val sortOption: SortOption = SortOption.DATE_OPENED,
    val sortDirection: SortDirection = SortDirection.DESCENDING,
    val viewStyle: ViewStyle = ViewStyle.GRID,
    val favoritesOnlyFilter: Boolean = false,
    val selectedIds: Set<Long> = emptySet(),
    val isImporting: Boolean = false,
    val missingIds: Set<Long> = emptySet()
)

class LibraryViewModel(
    private val repository: PdfLibraryRepository
) : ViewModel() {

    private val controls = MutableStateFlow(FilterAndUiControls())

    private val _messages = MutableSharedFlow<String>(extraBufferCapacity = 4)
    val messages = _messages.asSharedFlow()

    private val _openDocumentEvent = MutableSharedFlow<Long>(extraBufferCapacity = 2)
    val openDocumentEvent = _openDocumentEvent.asSharedFlow()

    private val coreStreams = combine(
        repository.allDocuments,
        repository.recentDocuments,
        repository.favoriteDocuments,
        repository.trashDocuments,
        repository.allFolders
    ) { allDocs, recents, favs, trash, folders ->
        CoreLibraryData(allDocs, recents, favs, trash, folders)
    }

    private val secondaryStreams = combine(
        repository.recentActivity,
        repository.analyticsSummary,
        repository.allBookmarks,
        repository.allNotes
    ) { activity, analytics, bookmarks, notes ->
        SecondaryLibraryData(activity, analytics, bookmarks, notes)
    }

    val uiState: StateFlow<LibraryUiState> = combine(
        coreStreams,
        secondaryStreams,
        controls
    ) { core, secondary, ctrl ->
        val filtered = core.allDocs
            .filter { doc ->
                val matchesSearch = ctrl.searchQuery.isBlank() ||
                    doc.displayName.contains(ctrl.searchQuery, ignoreCase = true) ||
                    doc.author.contains(ctrl.searchQuery, ignoreCase = true)
                val matchesFav = !ctrl.favoritesOnlyFilter || doc.isFavorite
                matchesSearch && matchesFav
            }
            .let { sortDocuments(it, ctrl.sortOption, ctrl.sortDirection) }

        val recentlyAdded = core.allDocs.sortedByDescending { it.createdAt }.take(12)

        LibraryUiState(
            allDocuments = filtered,
            recentDocuments = core.recents,
            recentlyAddedDocuments = recentlyAdded,
            favoriteDocuments = core.favs,
            trashDocuments = core.trash,
            folders = core.folders,
            recentActivity = secondary.activity,
            allBookmarks = secondary.bookmarks,
            allNotes = secondary.notes,
            analytics = secondary.analytics,
            missingDocumentIds = ctrl.missingIds,
            currentFolderId = ctrl.currentFolderId,
            searchQuery = ctrl.searchQuery,
            sortOption = ctrl.sortOption,
            sortDirection = ctrl.sortDirection,
            viewStyle = ctrl.viewStyle,
            favoritesOnlyFilter = ctrl.favoritesOnlyFilter,
            selectedIds = ctrl.selectedIds,
            isImporting = ctrl.isImporting
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = LibraryUiState()
    )

    init {
        viewModelScope.launch {
            repository.seedWelcomeGuideIfNeeded()
        }
        // Background file/URI availability verification so missing/moved files are surfaced immediately
        viewModelScope.launch {
            repository.allDocuments.collect { docs ->
                val missing = withContext(Dispatchers.IO) {
                    docs.filterNot { repository.isDocumentAccessible(it) }.map { it.id }.toSet()
                }
                controls.update { it.copy(missingIds = missing) }
            }
        }
    }

    fun setSearchQuery(query: String) {
        controls.update { it.copy(searchQuery = query) }
    }

    fun setSort(option: SortOption) {
        controls.update { curr ->
            val newDir = if (curr.sortOption == option) {
                if (curr.sortDirection == SortDirection.ASCENDING) SortDirection.DESCENDING else SortDirection.ASCENDING
            } else {
                if (option == SortOption.NAME || option == SortOption.AUTHOR) SortDirection.ASCENDING else SortDirection.DESCENDING
            }
            curr.copy(sortOption = option, sortDirection = newDir)
        }
    }

    fun toggleViewStyle() {
        controls.update {
            it.copy(viewStyle = if (it.viewStyle == ViewStyle.GRID) ViewStyle.LIST else ViewStyle.GRID)
        }
    }

    fun toggleFavoritesFilter() {
        controls.update { it.copy(favoritesOnlyFilter = !it.favoritesOnlyFilter) }
    }

    fun openFolder(folderId: Long?) {
        controls.update { it.copy(currentFolderId = folderId, selectedIds = emptySet()) }
    }

    fun toggleSelection(docId: Long) {
        controls.update { curr ->
            val next = curr.selectedIds.toMutableSet()
            if (!next.add(docId)) next.remove(docId)
            curr.copy(selectedIds = next)
        }
    }

    fun clearSelection() {
        controls.update { it.copy(selectedIds = emptySet()) }
    }

    fun selectAll(docIds: List<Long>) {
        controls.update { it.copy(selectedIds = docIds.toSet()) }
    }

    fun importPdfs(uris: List<Uri>, folderId: Long? = controls.value.currentFolderId, openFirst: Boolean = false) {
        if (uris.isEmpty()) return
        viewModelScope.launch {
            controls.update { it.copy(isImporting = true) }
            var addedCount = 0
            var duplicateCount = 0
            var firstDocId: Long? = null
            var lastError: String? = null

            for (uri in uris) {
                val res = repository.importPdfFromUriWithStatus(uri, folderId)
                res.onSuccess { outcome ->
                    if (firstDocId == null) firstDocId = outcome.document.id
                    if (outcome.wasDuplicate) duplicateCount++ else addedCount++
                }.onFailure { err ->
                    lastError = err.message
                }
            }

            controls.update { it.copy(isImporting = false) }
            when {
                addedCount > 0 && duplicateCount > 0 ->
                    _messages.tryEmit("Imported $addedCount book(s) · $duplicateCount already in library")
                addedCount > 0 ->
                    _messages.tryEmit(if (addedCount == 1) "Book added to your library" else "Imported $addedCount books")
                duplicateCount > 0 ->
                    _messages.tryEmit(if (duplicateCount == 1) "Book is already in your library" else "$duplicateCount book(s) already in library")
                lastError != null ->
                    _messages.tryEmit(lastError!!)
            }

            if (openFirst && firstDocId != null) {
                _openDocumentEvent.tryEmit(firstDocId!!)
            }
        }
    }

    fun toggleFavorite(doc: PdfDocumentEntity) {
        viewModelScope.launch { repository.toggleFavorite(doc.id, doc.isFavorite) }
    }

    fun renameDocument(doc: PdfDocumentEntity, newName: String) {
        viewModelScope.launch {
            repository.renameDocument(doc, newName)
                .onSuccess { _messages.tryEmit("Renamed to ${it.displayName}") }
                .onFailure { _messages.tryEmit("Could not rename book") }
        }
    }

    fun copyDocument(doc: PdfDocumentEntity) {
        viewModelScope.launch {
            repository.copyDocument(doc)
                .onSuccess { _messages.tryEmit("Created copy: ${it.displayName}") }
                .onFailure { _messages.tryEmit(it.message ?: "Copy failed") }
        }
    }

    fun moveDocument(docId: Long, targetFolderId: Long?) {
        viewModelScope.launch {
            repository.moveDocumentToFolder(docId, targetFolderId)
            _messages.tryEmit("Moved book to collection")
        }
    }

    fun softDeleteDocument(doc: PdfDocumentEntity) {
        viewModelScope.launch {
            repository.softDeleteDocument(doc.id)
            _messages.tryEmit("Moved to Trash")
        }
    }

    fun softDeleteSelected() {
        val ids = controls.value.selectedIds.toList()
        if (ids.isEmpty()) return
        viewModelScope.launch {
            ids.forEach { repository.softDeleteDocument(it) }
            controls.update { it.copy(selectedIds = emptySet()) }
            _messages.tryEmit("Moved ${ids.size} book(s) to Trash")
        }
    }

    fun moveSelectedToFolder(folderId: Long?) {
        val ids = controls.value.selectedIds.toList()
        if (ids.isEmpty()) return
        viewModelScope.launch {
            ids.forEach { repository.moveDocumentToFolder(it, folderId) }
            controls.update { it.copy(selectedIds = emptySet()) }
            _messages.tryEmit("Moved ${ids.size} book(s)")
        }
    }

    fun restoreDocument(docId: Long) {
        viewModelScope.launch {
            repository.restoreDocument(docId)
            _messages.tryEmit("Restored book to library")
        }
    }

    fun permanentlyDeleteDocument(doc: PdfDocumentEntity) {
        viewModelScope.launch {
            repository.permanentlyDeleteDocument(doc)
            _messages.tryEmit("Removed permanently")
        }
    }

    fun emptyTrash() {
        viewModelScope.launch {
            repository.emptyTrash()
            _messages.tryEmit("Trash emptied")
        }
    }

    fun createFolder(name: String, colorHex: Long = 0xFF7A4B2AL) {
        viewModelScope.launch {
            repository.createFolder(name, controls.value.currentFolderId, colorHex)
                .onSuccess { _messages.tryEmit("Created collection \"${it.name}\"") }
                .onFailure { _messages.tryEmit(it.message ?: "Could not create collection") }
        }
    }

    fun deleteFolder(folder: FolderEntity) {
        viewModelScope.launch {
            repository.deleteFolder(folder)
            if (controls.value.currentFolderId == folder.id) {
                controls.update { it.copy(currentFolderId = folder.parentId) }
            }
            _messages.tryEmit("Deleted collection \"${folder.name}\"")
        }
    }

    fun sortedDocumentsForFolder(folderId: Long?): List<PdfDocumentEntity> {
        val state = uiState.value
        val inFolder = if (folderId == null) {
            state.allDocuments
        } else {
            state.allDocuments.filter { it.folderId == folderId }
        }
        return sortDocuments(inFolder, state.sortOption, state.sortDirection)
    }

    private fun sortDocuments(
        docs: List<PdfDocumentEntity>,
        option: SortOption,
        direction: SortDirection
    ): List<PdfDocumentEntity> {
        val sorted = when (option) {
            SortOption.NAME -> docs.sortedBy { it.displayName.lowercase() }
            SortOption.AUTHOR -> docs.sortedBy { it.author.ifBlank { "zzz" }.lowercase() }
            SortOption.DATE_OPENED -> docs.sortedBy { it.lastOpenedAt }
            SortOption.DATE_ADDED -> docs.sortedBy { it.createdAt }
            SortOption.PROGRESS -> docs.sortedBy { it.readingProgress }
            SortOption.DATE_MODIFIED -> docs.sortedBy { it.lastModifiedAt }
            SortOption.SIZE -> docs.sortedBy { it.fileSizeBytes }
        }
        return if (direction == SortDirection.DESCENDING) sorted.reversed() else sorted
    }

    private data class CoreLibraryData(
        val allDocs: List<PdfDocumentEntity>,
        val recents: List<PdfDocumentEntity>,
        val favs: List<PdfDocumentEntity>,
        val trash: List<PdfDocumentEntity>,
        val folders: List<FolderEntity>
    )

    private data class SecondaryLibraryData(
        val activity: List<ActivityLogEntity>,
        val analytics: ReadingAnalyticsSummary,
        val bookmarks: List<BookmarkEntity>,
        val notes: List<NoteEntity>
    )

    class Factory(private val repository: PdfLibraryRepository) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            return LibraryViewModel(repository) as T
        }
    }
}
