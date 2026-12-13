package com.example.pdfreader.presentation.settings

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Backup
import androidx.compose.material.icons.filled.CleaningServices
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Restore
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.pdfreader.domain.model.PageLayoutMode
import com.example.pdfreader.domain.model.PageTurnSpeed
import com.example.pdfreader.domain.model.ReadingDirection
import com.example.pdfreader.domain.model.ReadingOrientation
import com.example.pdfreader.domain.model.ReadingTheme
import com.example.pdfreader.domain.model.ThemeMode
import com.example.pdfreader.domain.model.ZoomPreset
import com.example.pdfreader.utils.FileUtils
import com.example.ui.theme.EditorialSerifFontFamily

/**
 * BookFlow Settings Screen:
 * Default reading mode, default theme, 3D page-turn animation settings, reading direction,
 * default zoom, auto-hide toolbar, keep screen awake, spacing & margins, SAF JSON metadata
 * backup & restore, storage maintenance, and About BookFlow.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SettingsScreen(
    viewModel: SettingsViewModel,
    onShowMessage: (String) -> Unit
) {
    val prefs by viewModel.preferences.collectAsStateWithLifecycle()
    val cacheSizeBytes by viewModel.cacheSizeBytes.collectAsStateWithLifecycle()

    val exportBackupLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/json")
    ) { uri ->
        if (uri != null) {
            viewModel.exportMetadataBackup(uri, onShowMessage)
        }
    }

    val restoreBackupLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            viewModel.restoreMetadataBackup(uri, onShowMessage)
        }
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .testTag("settings_screen_list"),
        contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 16.dp, bottom = 110.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        item {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    text = "Settings",
                    fontFamily = EditorialSerifFontFamily,
                    fontWeight = FontWeight.Bold,
                    style = MaterialTheme.typography.headlineMedium
                )
                Text(
                    text = "Customize your BookFlow reading craft and local library",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        // 1. App Appearance & Default Reading Theme
        item {
            SettingsCard(title = "Appearance & Reading Theme") {
                Text("App Theme", style = MaterialTheme.typography.labelLarge)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    ThemeMode.entries.forEach { mode ->
                        FilterChip(
                            selected = prefs.themeMode == mode,
                            onClick = { viewModel.setThemeMode(mode) },
                            label = { Text(mode.label) },
                            modifier = Modifier.testTag("setting_app_theme_${mode.name}")
                        )
                    }
                }

                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                Text("Default Page Theme", style = MaterialTheme.typography.labelLarge)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    ReadingTheme.entries.forEach { theme ->
                        FilterChip(
                            selected = prefs.readingTheme == theme,
                            onClick = { viewModel.setReadingTheme(theme) },
                            label = { Text(theme.label) },
                            modifier = Modifier.testTag("setting_reading_theme_${theme.name}")
                        )
                    }
                }
            }
        }

        // 2. Default Reading Mode & Page-Turn Animation
        item {
            SettingsCard(title = "Reading Experience & 3D Page Flip") {
                Text("Default Reading Mode", style = MaterialTheme.typography.labelLarge)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    PageLayoutMode.entries.forEach { mode ->
                        FilterChip(
                            selected = prefs.defaultPageLayout == mode,
                            onClick = { viewModel.setDefaultPageLayout(mode) },
                            label = { Text(mode.label) },
                            modifier = Modifier.testTag("setting_layout_${mode.name}")
                        )
                    }
                }

                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                Text("Page-Turn Animation Speed", style = MaterialTheme.typography.labelLarge)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    PageTurnSpeed.entries.forEach { speed ->
                        FilterChip(
                            selected = prefs.pageTurnSpeed == speed,
                            onClick = { viewModel.setPageTurnSpeed(speed) },
                            label = { Text(speed.label) }
                        )
                    }
                }

                Column {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text("3D Page-Curl Depth", style = MaterialTheme.typography.labelLarge)
                        Text(
                            text = "${(prefs.pageCurlIntensity * 100).toInt()}%",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                    Slider(
                        value = prefs.pageCurlIntensity,
                        onValueChange = { viewModel.setPageCurlIntensity(it) },
                        valueRange = 0.35f..1.0f
                    )
                }

                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                Text("Reading Direction", style = MaterialTheme.typography.labelLarge)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    ReadingDirection.entries.forEach { dir ->
                        FilterChip(
                            selected = prefs.readingDirection == dir,
                            onClick = { viewModel.setReadingDirection(dir) },
                            label = { Text(dir.label) }
                        )
                    }
                }
            }
        }

        // 3. Zoom, Layout & Screen Behavior
        item {
            SettingsCard(title = "Viewport, Margins & Screen Behavior") {
                Text("Default Zoom", style = MaterialTheme.typography.labelLarge)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    ZoomPreset.entries.forEach { zoom ->
                        FilterChip(
                            selected = prefs.defaultZoom == zoom,
                            onClick = { viewModel.setDefaultZoom(zoom) },
                            label = { Text(zoom.label) }
                        )
                    }
                }

                Text("Screen Orientation", style = MaterialTheme.typography.labelLarge)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    ReadingOrientation.entries.forEach { orient ->
                        FilterChip(
                            selected = prefs.defaultOrientation == orient,
                            onClick = { viewModel.setDefaultOrientation(orient) },
                            label = { Text(orient.label) }
                        )
                    }
                }

                Column {
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text("Reading Margins", style = MaterialTheme.typography.labelLarge)
                        Text("${prefs.readingMarginsDp.toInt()} dp", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
                    }
                    Slider(
                        value = prefs.readingMarginsDp,
                        onValueChange = { viewModel.setReadingMarginsDp(it) },
                        valueRange = 0f..36f
                    )
                }

                Column {
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text("Continuous Page Spacing", style = MaterialTheme.typography.labelLarge)
                        Text("${prefs.pageSpacingDp.toInt()} dp", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
                    }
                    Slider(
                        value = prefs.pageSpacingDp,
                        onValueChange = { viewModel.setPageSpacingDp(it) },
                        valueRange = 0f..32f
                    )
                }

                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                SettingsToggleRow(
                    title = "Auto-Hide Reading Toolbar",
                    subtitle = "Fade top & bottom controls away after 4 seconds of reading",
                    checked = prefs.autoHideToolbar,
                    onCheckedChange = viewModel::setAutoHideToolbar,
                    testTag = "toggle_auto_hide_toolbar"
                )
                SettingsToggleRow(
                    title = "Keep Screen Awake",
                    subtitle = "Prevent screen sleep while actively reading a book",
                    checked = prefs.keepScreenAwake,
                    onCheckedChange = viewModel::setKeepScreenAwake,
                    testTag = "toggle_keep_screen_awake"
                )
                SettingsToggleRow(
                    title = "Show Reading Progress Bar",
                    subtitle = "Display subtle page progress ribbon along the reader edge",
                    checked = prefs.showReadingProgressBar,
                    onCheckedChange = viewModel::setShowProgressBar,
                    testTag = "toggle_show_progress_bar"
                )
            }
        }

        // 4. Backup & Restore Reading Metadata
        item {
            SettingsCard(title = "Backup & Restore Reading Metadata") {
                Text(
                    text = "Export your collections, reading progress, bookmarks, personal notes, highlights, and reading statistics to a portable JSON file.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Button(
                        onClick = { exportBackupLauncher.launch("bookflow_backup.json") },
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.weight(1f).testTag("btn_export_backup")
                    ) {
                        Icon(Icons.Filled.Backup, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Backup")
                    }
                    OutlinedButton(
                        onClick = { restoreBackupLauncher.launch(arrayOf("application/json", "*/*")) },
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.weight(1f).testTag("btn_restore_backup")
                    ) {
                        Icon(Icons.Filled.Restore, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Restore")
                    }
                }
            }
        }

        // 5. Storage & Maintenance
        item {
            SettingsCard(title = "Storage & History") {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Cover Thumbnail Cache", style = MaterialTheme.typography.titleSmall)
                        Text(
                            text = FileUtils.formatFileSize(cacheSizeBytes),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    OutlinedButton(
                        onClick = {
                            viewModel.clearThumbnailCache { onShowMessage("Cover cache cleared") }
                        },
                        shape = RoundedCornerShape(10.dp)
                    ) {
                        Icon(Icons.Filled.CleaningServices, null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Clear")
                    }
                }

                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Reading & Search History", style = MaterialTheme.typography.titleSmall)
                        Text(
                            text = "Clears recent opens & search queries without removing books",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    OutlinedButton(
                        onClick = {
                            viewModel.clearReadingHistory { onShowMessage("Reading history cleared") }
                        },
                        shape = RoundedCornerShape(10.dp)
                    ) {
                        Icon(Icons.Filled.History, null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Clear")
                    }
                }
            }
        }

        // 6. About BookFlow
        item {
            SettingsCard(title = "About BookFlow") {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Icon(
                        Icons.Filled.Info,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary
                    )
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(
                            text = "BookFlow PDF Book Reader · v1.0",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold
                        )
                        Text(
                            text = "Offline-first library powered by Android PdfRenderer, PDFBox, on-device ML Kit OCR, Room, and Jetpack Compose.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun SettingsCard(
    title: String,
    content: @Composable () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLowest,
        border = BorderStroke(0.75.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text(
                text = title,
                fontFamily = EditorialSerifFontFamily,
                fontWeight = FontWeight.Bold,
                style = MaterialTheme.typography.titleMedium
            )
            content()
        }
    }
}

@Composable
private fun SettingsToggleRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    testTag: String
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
            Text(text = title, style = MaterialTheme.typography.titleSmall)
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            modifier = Modifier.testTag(testTag)
        )
    }
}
