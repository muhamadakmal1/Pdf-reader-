package com.example.pdfreader.presentation.settings

import android.content.Context
import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.pdfreader.data.repository.PdfLibraryRepository
import com.example.pdfreader.data.repository.UserPreferencesRepository
import com.example.pdfreader.domain.model.PageLayoutMode
import com.example.pdfreader.domain.model.PageTurnSpeed
import com.example.pdfreader.domain.model.ReadingDirection
import com.example.pdfreader.domain.model.ReadingOrientation
import com.example.pdfreader.domain.model.ReadingTheme
import com.example.pdfreader.domain.model.ThemeMode
import com.example.pdfreader.domain.model.UserPreferences
import com.example.pdfreader.domain.model.ZoomPreset
import com.example.pdfreader.pdf.renderer.PdfDocumentEngine
import com.example.pdfreader.utils.FileUtils
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class SettingsViewModel(
    private val appContext: Context,
    private val preferencesRepository: UserPreferencesRepository,
    private val libraryRepository: PdfLibraryRepository,
    private val documentEngine: PdfDocumentEngine
) : ViewModel() {

    val preferences: StateFlow<UserPreferences> = preferencesRepository.preferencesFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), UserPreferences())

    private val _cacheSizeBytes = MutableStateFlow(0L)
    val cacheSizeBytes: StateFlow<Long> = _cacheSizeBytes.asStateFlow()

    init {
        refreshCacheSize()
    }

    fun refreshCacheSize() {
        viewModelScope.launch {
            val size = withContext(Dispatchers.IO) {
                FileUtils.thumbnailCacheDir(appContext)
                    .walkTopDown()
                    .filter { it.isFile }
                    .sumOf { it.length() }
            }
            _cacheSizeBytes.value = size
        }
    }

    fun setThemeMode(mode: ThemeMode) = viewModelScope.launch { preferencesRepository.setThemeMode(mode) }
    fun setDefaultPageLayout(layout: PageLayoutMode) = viewModelScope.launch { preferencesRepository.setDefaultPageLayout(layout) }
    fun setDefaultZoom(zoom: ZoomPreset) = viewModelScope.launch { preferencesRepository.setDefaultZoom(zoom) }
    fun setDefaultOrientation(orientation: ReadingOrientation) = viewModelScope.launch { preferencesRepository.setDefaultOrientation(orientation) }
    fun setReadingTheme(theme: ReadingTheme) = viewModelScope.launch { preferencesRepository.setReadingTheme(theme) }
    fun setReadingDirection(direction: ReadingDirection) = viewModelScope.launch { preferencesRepository.setReadingDirection(direction) }
    fun setPageTurnSpeed(speed: PageTurnSpeed) = viewModelScope.launch { preferencesRepository.setPageTurnSpeed(speed) }
    fun setPageCurlIntensity(intensity: Float) = viewModelScope.launch { preferencesRepository.setPageCurlIntensity(intensity) }
    fun setAutoHideToolbar(enabled: Boolean) = viewModelScope.launch { preferencesRepository.setAutoHideToolbar(enabled) }
    fun setKeepScreenAwake(enabled: Boolean) = viewModelScope.launch { preferencesRepository.setKeepScreenAwake(enabled) }
    fun setPageSpacingDp(spacingDp: Float) = viewModelScope.launch { preferencesRepository.setPageSpacingDp(spacingDp) }
    fun setReadingMarginsDp(marginsDp: Float) = viewModelScope.launch { preferencesRepository.setReadingMarginsDp(marginsDp) }
    fun setShowProgressBar(show: Boolean) = viewModelScope.launch { preferencesRepository.setShowProgressBar(show) }

    fun exportMetadataBackup(destinationUri: Uri, onComplete: (String) -> Unit) {
        viewModelScope.launch {
            libraryRepository.exportMetadataBackup(destinationUri)
                .onSuccess { count -> onComplete("Backed up metadata for $count book(s)") }
                .onFailure { err -> onComplete("Backup failed: ${err.message ?: "unknown error"}") }
        }
    }

    fun restoreMetadataBackup(sourceUri: Uri, onComplete: (String) -> Unit) {
        viewModelScope.launch {
            libraryRepository.restoreMetadataBackup(sourceUri)
                .onSuccess { msg -> onComplete(msg) }
                .onFailure { err -> onComplete("Restore failed: ${err.message ?: "invalid backup file"}") }
        }
    }

    fun clearThumbnailCache(onComplete: () -> Unit) {
        viewModelScope.launch {
            withContext(Dispatchers.IO) {
                documentEngine.clearMemoryCache()
                FileUtils.thumbnailCacheDir(appContext).listFiles()?.forEach { file -> file.delete() }
            }
            refreshCacheSize()
            onComplete()
        }
    }

    fun clearReadingHistory(onComplete: () -> Unit) {
        viewModelScope.launch {
            libraryRepository.clearRecentHistory()
            libraryRepository.clearSearchHistory()
            onComplete()
        }
    }

    class Factory(
        private val appContext: Context,
        private val preferencesRepository: UserPreferencesRepository,
        private val libraryRepository: PdfLibraryRepository,
        private val documentEngine: PdfDocumentEngine
    ) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            return SettingsViewModel(appContext, preferencesRepository, libraryRepository, documentEngine) as T
        }
    }
}
