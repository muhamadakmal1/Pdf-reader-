package com.example.pdfreader.data.repository

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.pdfreader.domain.model.PageLayoutMode
import com.example.pdfreader.domain.model.PageTurnSpeed
import com.example.pdfreader.domain.model.ReadingDirection
import com.example.pdfreader.domain.model.ReadingOrientation
import com.example.pdfreader.domain.model.ReadingTheme
import com.example.pdfreader.domain.model.ThemeMode
import com.example.pdfreader.domain.model.UserPreferences
import com.example.pdfreader.domain.model.ZoomPreset
import com.example.pdfreader.utils.AppLogger
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import java.io.IOException

private val Context.bookFlowDataStore: DataStore<Preferences> by preferencesDataStore(name = "bookflow_prefs")

class UserPreferencesRepository(private val context: Context) {

    private object Keys {
        val THEME_MODE = stringPreferencesKey("theme_mode")
        val PAGE_LAYOUT = stringPreferencesKey("page_layout")
        val ZOOM_PRESET = stringPreferencesKey("zoom_preset")
        val ORIENTATION = stringPreferencesKey("orientation")
        val READING_THEME = stringPreferencesKey("reading_theme")
        val READING_DIRECTION = stringPreferencesKey("reading_direction")
        val PAGE_TURN_SPEED = stringPreferencesKey("page_turn_speed")
        val PAGE_CURL_INTENSITY = floatPreferencesKey("page_curl_intensity")
        val BRIGHTNESS = floatPreferencesKey("reading_brightness")
        val AUTO_HIDE_TOOLBAR = booleanPreferencesKey("auto_hide_toolbar")
        val KEEP_SCREEN_AWAKE = booleanPreferencesKey("keep_screen_awake")
        val PAGE_SPACING_DP = floatPreferencesKey("page_spacing_dp")
        val READING_MARGINS_DP = floatPreferencesKey("reading_margins_dp")
        val CUSTOM_CANVAS_BG_HEX = longPreferencesKey("custom_canvas_bg_hex")
        val AUTO_SAVE = booleanPreferencesKey("auto_save")
        val LANGUAGE = stringPreferencesKey("language_code")
        val SHOW_ZOOM_TOOLBAR = booleanPreferencesKey("show_zoom_toolbar")
        val SHOW_EDIT_TOOLBAR = booleanPreferencesKey("show_edit_toolbar")
        val SHOW_PROGRESS_BAR = booleanPreferencesKey("show_progress_bar")
        val SAMPLE_SEEDED = booleanPreferencesKey("sample_bookflow_seeded")
    }

    val preferencesFlow: Flow<UserPreferences> = context.bookFlowDataStore.data
        .catch { exception ->
            if (exception is IOException) {
                AppLogger.e("UserPrefs", "Error reading DataStore preferences", exception)
                emit(emptyPreferences())
            } else {
                throw exception
            }
        }
        .map { prefs ->
            UserPreferences(
                themeMode = prefs[Keys.THEME_MODE]?.let { runCatching { ThemeMode.valueOf(it) }.getOrNull() } ?: ThemeMode.SYSTEM,
                defaultPageLayout = parseLayoutMode(prefs[Keys.PAGE_LAYOUT]),
                defaultZoom = parseZoomPreset(prefs[Keys.ZOOM_PRESET]),
                defaultOrientation = prefs[Keys.ORIENTATION]?.let { runCatching { ReadingOrientation.valueOf(it) }.getOrNull() } ?: ReadingOrientation.AUTO,
                readingTheme = parseReadingTheme(prefs[Keys.READING_THEME]),
                readingDirection = prefs[Keys.READING_DIRECTION]?.let { runCatching { ReadingDirection.valueOf(it) }.getOrNull() } ?: ReadingDirection.LTR,
                pageTurnSpeed = prefs[Keys.PAGE_TURN_SPEED]?.let { runCatching { PageTurnSpeed.valueOf(it) }.getOrNull() } ?: PageTurnSpeed.NORMAL,
                pageCurlIntensity = (prefs[Keys.PAGE_CURL_INTENSITY] ?: 0.85f).coerceIn(0.35f, 1.0f),
                readingBrightness = prefs[Keys.BRIGHTNESS] ?: -1f,
                autoHideToolbar = prefs[Keys.AUTO_HIDE_TOOLBAR] ?: true,
                keepScreenAwake = prefs[Keys.KEEP_SCREEN_AWAKE] ?: true,
                pageSpacingDp = (prefs[Keys.PAGE_SPACING_DP] ?: 12f).coerceIn(0f, 36f),
                readingMarginsDp = (prefs[Keys.READING_MARGINS_DP] ?: 12f).coerceIn(0f, 40f),
                customCanvasBgHex = prefs[Keys.CUSTOM_CANVAS_BG_HEX] ?: 0L,
                autoSaveEnabled = prefs[Keys.AUTO_SAVE] ?: true,
                languageCode = prefs[Keys.LANGUAGE] ?: "en",
                showZoomControlsInToolbar = prefs[Keys.SHOW_ZOOM_TOOLBAR] ?: true,
                showQuickEditInToolbar = prefs[Keys.SHOW_EDIT_TOOLBAR] ?: true,
                showReadingProgressBar = prefs[Keys.SHOW_PROGRESS_BAR] ?: true,
                sampleGuideSeeded = prefs[Keys.SAMPLE_SEEDED] ?: false
            )
        }

    private fun parseLayoutMode(raw: String?): PageLayoutMode {
        if (raw == null) return PageLayoutMode.PAGE_FLIP_3D
        return when (raw) {
            "SINGLE_PAGE_HORIZONTAL" -> PageLayoutMode.SINGLE_PAGE
            "TWO_PAGE_SPREAD" -> PageLayoutMode.CLASSIC_BOOK
            else -> runCatching { PageLayoutMode.valueOf(raw) }.getOrDefault(PageLayoutMode.PAGE_FLIP_3D)
        }
    }

    private fun parseZoomPreset(raw: String?): ZoomPreset {
        if (raw == null) return ZoomPreset.FIT_WIDTH
        return when (raw) {
            "FIT_SCREEN" -> ZoomPreset.FIT_PAGE
            else -> runCatching { ZoomPreset.valueOf(raw) }.getOrDefault(ZoomPreset.FIT_WIDTH)
        }
    }

    private fun parseReadingTheme(raw: String?): ReadingTheme {
        if (raw == null) return ReadingTheme.ORIGINAL
        return when (raw) {
            "DAY" -> ReadingTheme.ORIGINAL
            else -> runCatching { ReadingTheme.valueOf(raw) }.getOrDefault(ReadingTheme.ORIGINAL)
        }
    }

    suspend fun setThemeMode(mode: ThemeMode) = update { it[Keys.THEME_MODE] = mode.name }
    suspend fun setDefaultPageLayout(layout: PageLayoutMode) = update { it[Keys.PAGE_LAYOUT] = layout.name }
    suspend fun setDefaultZoom(zoom: ZoomPreset) = update { it[Keys.ZOOM_PRESET] = zoom.name }
    suspend fun setDefaultOrientation(orientation: ReadingOrientation) = update { it[Keys.ORIENTATION] = orientation.name }
    suspend fun setReadingTheme(theme: ReadingTheme) = update { it[Keys.READING_THEME] = theme.name }
    suspend fun setReadingDirection(direction: ReadingDirection) = update { it[Keys.READING_DIRECTION] = direction.name }
    suspend fun setPageTurnSpeed(speed: PageTurnSpeed) = update { it[Keys.PAGE_TURN_SPEED] = speed.name }
    suspend fun setPageCurlIntensity(intensity: Float) = update { it[Keys.PAGE_CURL_INTENSITY] = intensity.coerceIn(0.35f, 1.0f) }
    suspend fun setReadingBrightness(brightness: Float) = update { it[Keys.BRIGHTNESS] = brightness }
    suspend fun setAutoHideToolbar(enabled: Boolean) = update { it[Keys.AUTO_HIDE_TOOLBAR] = enabled }
    suspend fun setKeepScreenAwake(enabled: Boolean) = update { it[Keys.KEEP_SCREEN_AWAKE] = enabled }
    suspend fun setPageSpacingDp(spacingDp: Float) = update { it[Keys.PAGE_SPACING_DP] = spacingDp.coerceIn(0f, 36f) }
    suspend fun setReadingMarginsDp(marginsDp: Float) = update { it[Keys.READING_MARGINS_DP] = marginsDp.coerceIn(0f, 40f) }
    suspend fun setCustomCanvasBgHex(argb: Long) = update { it[Keys.CUSTOM_CANVAS_BG_HEX] = argb }
    suspend fun setAutoSave(enabled: Boolean) = update { it[Keys.AUTO_SAVE] = enabled }
    suspend fun setLanguage(code: String) = update { it[Keys.LANGUAGE] = code }
    suspend fun setShowZoomControls(show: Boolean) = update { it[Keys.SHOW_ZOOM_TOOLBAR] = show }
    suspend fun setShowQuickEdit(show: Boolean) = update { it[Keys.SHOW_EDIT_TOOLBAR] = show }
    suspend fun setShowProgressBar(show: Boolean) = update { it[Keys.SHOW_PROGRESS_BAR] = show }
    suspend fun markSampleGuideSeeded() = update { it[Keys.SAMPLE_SEEDED] = true }

    private suspend fun update(transform: (androidx.datastore.preferences.core.MutablePreferences) -> Unit) {
        try {
            context.bookFlowDataStore.edit(transform)
        } catch (e: Exception) {
            AppLogger.e("UserPrefs", "Failed updating DataStore preferences", e)
        }
    }
}
