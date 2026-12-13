package com.example.pdfreader.presentation.reader

import android.graphics.Bitmap
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.FormatListBulleted
import androidx.compose.material.icons.automirrored.filled.MenuBook
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AutoFixHigh
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.BookmarkBorder
import androidx.compose.material.icons.filled.Brightness6
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.DocumentScanner
import androidx.compose.material.icons.filled.EditNote
import androidx.compose.material.icons.filled.GridView
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.NoteAdd
import androidx.compose.material.icons.filled.ScreenRotation
import androidx.compose.material.icons.filled.ViewAgenda
import androidx.compose.material.icons.filled.ViewCarousel
import androidx.compose.material.icons.filled.ViewDay
import androidx.compose.material.icons.filled.ZoomIn
import androidx.compose.material.icons.filled.ZoomOut
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.pdfreader.data.database.entity.BookmarkEntity
import com.example.pdfreader.data.database.entity.NoteEntity
import com.example.pdfreader.domain.model.PageLayoutMode
import com.example.pdfreader.domain.model.PageTextResult
import com.example.pdfreader.domain.model.PageTurnSpeed
import com.example.pdfreader.domain.model.PdfMetadata
import com.example.pdfreader.domain.model.PdfOutlineEntry
import com.example.pdfreader.domain.model.ReadingDirection
import com.example.pdfreader.domain.model.ReadingOrientation
import com.example.pdfreader.domain.model.ReadingTheme
import com.example.pdfreader.domain.model.ZoomPreset
import com.example.pdfreader.pdf.renderer.PdfSession
import com.example.pdfreader.utils.FileUtils
import com.example.ui.theme.AntiqueGold
import com.example.ui.theme.CrimsonRibbon

private val CustomCanvasSwatches = listOf(
    0L to "Auto",
    0xFFFAF7F2L to "Ivory",
    0xFFF2EADCL to "Linen",
    0xFFE5D7BFL to "Parchment",
    0xFF231F1BL to "Espresso",
    0xFF100F0EL to "Obsidian"
)

private val NoteColorOptions = listOf(
    0xFFC59A4BL, // Antique Gold
    0xFF7A4B2AL, // Saddle Brown
    0xFF566B57L, // Library Sage
    0xFFA83232L, // Crimson Ribbon
    0xFF45668EL  // Slate Ink
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BookAppearanceSheet(
    state: ReaderUiState,
    onSelectLayoutMode: (PageLayoutMode) -> Unit,
    onSelectTheme: (ReadingTheme) -> Unit,
    onSelectCustomCanvasBg: (Long) -> Unit,
    onSetBrightness: (Float) -> Unit,
    onSetMargins: (Float) -> Unit,
    onSetPageSpacing: (Float) -> Unit,
    onSelectDirection: (ReadingDirection) -> Unit,
    onSelectTurnSpeed: (PageTurnSpeed) -> Unit,
    onSetCurlIntensity: (Float) -> Unit,
    onSelectOrientation: (ReadingOrientation) -> Unit,
    onApplyZoomPreset: (ZoomPreset) -> Unit,
    onZoomIn: () -> Unit,
    onZoomOut: () -> Unit,
    onToggleAutoHide: (Boolean) -> Unit,
    onToggleKeepAwake: (Boolean) -> Unit,
    onDismiss: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surfaceContainerLow
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .padding(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(18.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("Reading Atmosphere", style = MaterialTheme.typography.headlineSmall)
                IconButton(onClick = onDismiss) {
                    Icon(Icons.Filled.Close, contentDescription = "Close appearance settings")
                }
            }

            // 1. Reading Modes (All 5)
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Reading Mode", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    items(PageLayoutMode.entries) { mode ->
                        val selected = state.layoutMode == mode
                        val icon = when (mode) {
                            PageLayoutMode.PAGE_FLIP_3D -> Icons.Filled.AutoFixHigh
                            PageLayoutMode.CLASSIC_BOOK -> Icons.AutoMirrored.Filled.MenuBook
                            PageLayoutMode.SINGLE_PAGE -> Icons.Filled.ViewDay
                            PageLayoutMode.CONTINUOUS_VERTICAL -> Icons.Filled.ViewAgenda
                            PageLayoutMode.HORIZONTAL_SWIPE -> Icons.Filled.ViewCarousel
                        }
                        Surface(
                            onClick = { onSelectLayoutMode(mode) },
                            shape = RoundedCornerShape(14.dp),
                            color = if (selected) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainer,
                            border = BorderStroke(
                                if (selected) 1.5.dp else 0.75.dp,
                                if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant
                            ),
                            modifier = Modifier.testTag("mode_${mode.name.lowercase()}")
                        ) {
                            Column(
                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Icon(
                                    icon,
                                    contentDescription = mode.label,
                                    tint = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(20.dp)
                                )
                                Text(
                                    mode.label,
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                                    color = if (selected) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurface
                                )
                            }
                        }
                    }
                }
            }

            // 2. All 7 Reading Themes
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Paper & Theme", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    items(ReadingTheme.entries) { theme ->
                        val selected = state.readingTheme == theme
                        val previewBg = readingThemePageSurfaceColor(theme)
                        val previewInk = if (theme.isDark) Color(0xFFF2EBE0) else Color(0xFF211B16)
                        Surface(
                            onClick = { onSelectTheme(theme) },
                            shape = RoundedCornerShape(14.dp),
                            color = previewBg,
                            border = BorderStroke(
                                if (selected) 2.2.dp else 1.dp,
                                if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant
                            ),
                            modifier = Modifier
                                .width(86.dp)
                                .testTag("theme_${theme.name.lowercase()}")
                        ) {
                            Column(
                                modifier = Modifier.padding(vertical = 10.dp, horizontal = 6.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Text(
                                    "Aa",
                                    style = MaterialTheme.typography.titleLarge,
                                    color = previewInk
                                )
                                Text(
                                    theme.label,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = previewInk.copy(alpha = 0.85f),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                }
                if (state.isDocumentScanned) {
                    Text(
                        "Scanned image PDF: paper themes tint the rendered page image rather than recoloring vector text.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            // 3. Custom Canvas Backdrop
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Backdrop Surface", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    CustomCanvasSwatches.forEach { (hex, label) ->
                        val selected = state.customCanvasBgHex == hex
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Box(
                                modifier = Modifier
                                    .size(34.dp)
                                    .clip(CircleShape)
                                    .background(if (hex == 0L) MaterialTheme.colorScheme.surfaceVariant else Color(hex))
                                    .border(
                                        width = if (selected) 2.5.dp else 1.dp,
                                        color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline,
                                        shape = CircleShape
                                    )
                                    .clickable { onSelectCustomCanvasBg(hex) },
                                contentAlignment = Alignment.Center
                            ) {
                                if (selected) {
                                    Icon(
                                        Icons.Filled.Check,
                                        contentDescription = label,
                                        modifier = Modifier.size(16.dp),
                                        tint = if (hex == 0xFF100F0EL || hex == 0xFF231F1BL) Color.White else MaterialTheme.colorScheme.primary
                                    )
                                }
                            }
                            Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
            }

            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

            // 4. Brightness
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Icon(Icons.Filled.Brightness6, null, modifier = Modifier.size(18.dp), tint = MaterialTheme.colorScheme.primary)
                        Text(
                            if (state.brightness < 0f) "Brightness: System" else "Brightness: ${(state.brightness * 100).toInt()}%",
                            style = MaterialTheme.typography.titleSmall
                        )
                    }
                    if (state.brightness >= 0f) {
                        TextButton(onClick = { onSetBrightness(-1f) }) { Text("System") }
                    }
                }
                Slider(
                    value = if (state.brightness < 0f) 0.55f else state.brightness,
                    onValueChange = onSetBrightness,
                    valueRange = 0.08f..1.0f
                )
            }

            // 5. Zoom Presets & Fine Zoom
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Zoom (${(state.zoomScale * 100).toInt()}%)", style = MaterialTheme.typography.titleSmall)
                    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        IconButton(onClick = onZoomOut, modifier = Modifier.testTag("btn_zoom_out")) {
                            Icon(Icons.Filled.ZoomOut, contentDescription = "Zoom out")
                        }
                        IconButton(onClick = onZoomIn, modifier = Modifier.testTag("btn_zoom_in")) {
                            Icon(Icons.Filled.ZoomIn, contentDescription = "Zoom in")
                        }
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    ZoomPreset.entries.forEach { preset ->
                        FilterChip(
                            selected = kotlin.math.abs(state.zoomScale - preset.scaleFactor) < 0.06f,
                            onClick = { onApplyZoomPreset(preset) },
                            label = { Text(preset.label) }
                        )
                    }
                }
            }

            // 6. Margins & Page Spacing
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("Margins: ${state.readingMarginsDp.toInt()}dp", style = MaterialTheme.typography.labelMedium)
                    Slider(value = state.readingMarginsDp, onValueChange = onSetMargins, valueRange = 0f..32f)
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text("Spacing: ${state.pageSpacingDp.toInt()}dp", style = MaterialTheme.typography.labelMedium)
                    Slider(value = state.pageSpacingDp, onValueChange = onSetPageSpacing, valueRange = 4f..32f)
                }
            }

            // 7. Page Turn Direction, Speed & Curl Realism
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Direction & Page Turn", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    ReadingDirection.entries.forEach { dir ->
                        FilterChip(
                            selected = state.readingDirection == dir,
                            onClick = { onSelectDirection(dir) },
                            label = { Text(dir.label) }
                        )
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    PageTurnSpeed.entries.forEach { spd ->
                        FilterChip(
                            selected = state.pageTurnSpeed == spd,
                            onClick = { onSelectTurnSpeed(spd) },
                            label = { Text(spd.label) }
                        )
                    }
                }
                if (state.layoutMode == PageLayoutMode.PAGE_FLIP_3D) {
                    Text("3D Curl Depth: ${(state.pageCurlIntensity * 100).toInt()}%", style = MaterialTheme.typography.labelMedium)
                    Slider(value = state.pageCurlIntensity, onValueChange = onSetCurlIntensity, valueRange = 0.4f..1.0f)
                }
            }

            // 8. Orientation & Behavior Toggles
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Icon(Icons.Filled.ScreenRotation, null, modifier = Modifier.size(16.dp), tint = MaterialTheme.colorScheme.primary)
                    Text("Orientation", style = MaterialTheme.typography.titleSmall)
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    ReadingOrientation.entries.forEach { ori ->
                        FilterChip(
                            selected = state.orientation == ori,
                            onClick = { onSelectOrientation(ori) },
                            label = { Text(ori.label) }
                        )
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("Auto-hide toolbar", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
                    Text("Fade controls away during quiet reading", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Switch(checked = state.autoHideToolbar, onCheckedChange = onToggleAutoHide)
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("Keep screen awake", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
                    Text("Prevent screen timeout while reading", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Switch(checked = state.keepScreenAwake, onCheckedChange = onToggleKeepAwake)
            }
        }
    }
}

/**
 * Unified 4-tab Contents & Marginalia Bottom Sheet:
 * 1. Table of Contents (PDF Document Outline)
 * 2. Page Thumbnails Grid (lazy rendered real PDF pages)
 * 3. Bookmarks
 * 4. Personal Notes
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BookNavigationAndNotesSheet(
    session: PdfSession,
    documentVersion: Int,
    currentPage: Int,
    totalPages: Int,
    outline: List<PdfOutlineEntry>,
    bookmarks: List<BookmarkEntity>,
    notes: List<NoteEntity>,
    initialTab: Int = 0,
    onJumpToPage: (Int) -> Unit,
    onToggleCurrentBookmark: () -> Unit,
    onDeleteBookmark: (Long) -> Unit,
    onAddNoteClicked: () -> Unit,
    onEditNote: (NoteEntity) -> Unit,
    onDeleteNote: (Long) -> Unit,
    onDismiss: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var selectedTab by remember(initialTab) { mutableIntStateOf(initialTab.coerceIn(0, 3)) }
    val tabs = listOf("Contents", "Pages", "Bookmarks", "Notes")

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surfaceContainerLow
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 380.dp, max = 560.dp)
                .padding(bottom = 16.dp)
        ) {
            TabRow(
                selectedTabIndex = selectedTab,
                containerColor = Color.Transparent
            ) {
                tabs.forEachIndexed { idx, title ->
                    Tab(
                        selected = selectedTab == idx,
                        onClick = { selectedTab = idx },
                        text = { Text(title, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                        modifier = Modifier.testTag("nav_sheet_tab_${title.lowercase()}")
                    )
                }
            }

            when (selectedTab) {
                0 -> {
                    // Table of Contents / Document Outline
                    if (outline.isEmpty()) {
                        Box(
                            modifier = Modifier.fillMaxSize().padding(32.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Icon(Icons.AutoMirrored.Filled.FormatListBulleted, null, modifier = Modifier.size(36.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                                Text("No Table of Contents", style = MaterialTheme.typography.titleMedium)
                                Text(
                                    "This PDF does not include an embedded document outline. Use Pages thumbnails or Search to navigate.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    } else {
                        LazyColumn(
                            contentPadding = PaddingValues(16.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            items(outline) { entry ->
                                val isCurrent = entry.pageIndex == currentPage
                                Surface(
                                    onClick = {
                                        onJumpToPage(entry.pageIndex)
                                        onDismiss()
                                    },
                                    shape = RoundedCornerShape(10.dp),
                                    color = if (isCurrent) MaterialTheme.colorScheme.primaryContainer else Color.Transparent
                                ) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(
                                                start = (12 + entry.level * 16).dp,
                                                end = 12.dp,
                                                top = 10.dp,
                                                bottom = 10.dp
                                            ),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Text(
                                            entry.title,
                                            style = if (entry.level == 0) MaterialTheme.typography.titleSmall else MaterialTheme.typography.bodyMedium,
                                            modifier = Modifier.weight(1f),
                                            maxLines = 2,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        Spacer(Modifier.width(10.dp))
                                        Text(
                                            "p. ${entry.pageIndex + 1}",
                                            style = MaterialTheme.typography.labelMedium,
                                            color = MaterialTheme.colorScheme.primary
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                1 -> {
                    // Lazy-Rendered Real PDF Page Thumbnails Grid
                    LazyVerticalGrid(
                        columns = GridCells.Adaptive(minSize = 104.dp),
                        contentPadding = PaddingValues(16.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        items(totalPages) { pageIdx ->
                            PageThumbnailTile(
                                session = session,
                                pageIndex = pageIdx,
                                documentVersion = documentVersion,
                                isSelected = pageIdx == currentPage,
                                onClick = {
                                    onJumpToPage(pageIdx)
                                    onDismiss()
                                }
                            )
                        }
                    }
                }

                2 -> {
                    // Bookmarks List
                    Column(modifier = Modifier.fillMaxSize().padding(16.dp)) {
                        val isCurrentBookmarked = bookmarks.any { it.pageIndex == currentPage }
                        OutlinedButton(
                            onClick = onToggleCurrentBookmark,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Icon(
                                if (isCurrentBookmarked) Icons.Filled.Bookmark else Icons.Filled.BookmarkBorder,
                                null,
                                tint = CrimsonRibbon
                            )
                            Spacer(Modifier.width(8.dp))
                            Text(if (isCurrentBookmarked) "Remove Bookmark on Page ${currentPage + 1}" else "Bookmark Page ${currentPage + 1}")
                        }
                        Spacer(Modifier.height(12.dp))
                        if (bookmarks.isEmpty()) {
                            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                                Text("No bookmarks yet.", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        } else {
                            LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                items(bookmarks, key = { it.id }) { bm ->
                                    Surface(
                                        onClick = {
                                            onJumpToPage(bm.pageIndex)
                                            onDismiss()
                                        },
                                        shape = RoundedCornerShape(12.dp),
                                        color = MaterialTheme.colorScheme.surfaceContainer
                                    ) {
                                        Row(
                                            modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 10.dp),
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Icon(Icons.Filled.Bookmark, null, tint = CrimsonRibbon, modifier = Modifier.size(20.dp))
                                            Spacer(Modifier.width(12.dp))
                                            Column(modifier = Modifier.weight(1f)) {
                                                Text(bm.label, style = MaterialTheme.typography.titleSmall)
                                                Text("Page ${bm.pageIndex + 1} · ${FileUtils.formatDate(bm.createdAt)}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                            }
                                            IconButton(onClick = { onDeleteBookmark(bm.id) }) {
                                                Icon(Icons.Filled.Delete, contentDescription = "Delete bookmark", tint = MaterialTheme.colorScheme.onSurfaceVariant)
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                3 -> {
                    // Personal Notes List
                    Column(modifier = Modifier.fillMaxSize().padding(16.dp)) {
                        Button(
                            onClick = onAddNoteClicked,
                            modifier = Modifier.fillMaxWidth().testTag("btn_add_personal_note")
                        ) {
                            Icon(Icons.Filled.NoteAdd, null)
                            Spacer(Modifier.width(8.dp))
                            Text("Add Note on Page ${currentPage + 1}")
                        }
                        Spacer(Modifier.height(12.dp))
                        if (notes.isEmpty()) {
                            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                                Text(
                                    "Your personal notes & reflections for this book will appear here.",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        } else {
                            LazyColumn(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                items(notes, key = { it.id }) { note ->
                                    Surface(
                                        onClick = {
                                            onJumpToPage(note.pageIndex)
                                            onDismiss()
                                        },
                                        shape = RoundedCornerShape(14.dp),
                                        color = MaterialTheme.colorScheme.surfaceContainer,
                                        border = BorderStroke(1.dp, Color(note.colorArgb).copy(alpha = 0.4f))
                                    ) {
                                        Column(modifier = Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                            Row(
                                                modifier = Modifier.fillMaxWidth(),
                                                horizontalArrangement = Arrangement.SpaceBetween,
                                                verticalAlignment = Alignment.CenterVertically
                                            ) {
                                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                                    Box(modifier = Modifier.size(10.dp).clip(CircleShape).background(Color(note.colorArgb)))
                                                    Text("Page ${note.pageIndex + 1}", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
                                                    Text("· ${FileUtils.formatDate(note.updatedAt)}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                                }
                                                Row {
                                                    IconButton(onClick = { onEditNote(note) }, modifier = Modifier.size(32.dp)) {
                                                        Icon(Icons.Filled.EditNote, contentDescription = "Edit note", modifier = Modifier.size(18.dp))
                                                    }
                                                    IconButton(onClick = { onDeleteNote(note.id) }, modifier = Modifier.size(32.dp)) {
                                                        Icon(Icons.Filled.Delete, contentDescription = "Delete note", modifier = Modifier.size(18.dp))
                                                    }
                                                }
                                            }
                                            if (note.excerpt.isNotBlank()) {
                                                Text(
                                                    "\"${note.excerpt}\"",
                                                    style = MaterialTheme.typography.bodySmall,
                                                    fontStyle = FontStyle.Italic,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                    maxLines = 2,
                                                    overflow = TextOverflow.Ellipsis
                                                )
                                            }
                                            Text(note.content, style = MaterialTheme.typography.bodyMedium)
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun PageThumbnailTile(
    session: PdfSession,
    pageIndex: Int,
    documentVersion: Int,
    isSelected: Boolean,
    onClick: () -> Unit
) {
    var bmp by remember(pageIndex, documentVersion) { mutableStateOf<Bitmap?>(session.getCachedBitmap(pageIndex, 220)) }
    LaunchedEffect(session, pageIndex, documentVersion) {
        session.renderPage(pageIndex, 220).onSuccess { bmp = it }
    }

    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(4.dp),
        modifier = Modifier.clickable(onClick = onClick)
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(0.72f),
            shape = RoundedCornerShape(8.dp),
            color = Color.White,
            border = BorderStroke(
                if (isSelected) 2.5.dp else 0.8.dp,
                if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant
            ),
            shadowElevation = if (isSelected) 4.dp else 1.dp
        ) {
            val image = bmp
            if (image != null && !image.isRecycled) {
                Image(
                    bitmap = image.asImageBitmap(),
                    contentDescription = "Page ${pageIndex + 1} thumbnail",
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
            } else {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                }
            }
        }
        Text(
            "${pageIndex + 1}",
            style = MaterialTheme.typography.labelSmall,
            fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal,
            color = if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

@Composable
fun PersonalNoteEditorDialog(
    pageIndex: Int,
    initialContent: String = "",
    initialExcerpt: String = "",
    initialColorArgb: Long = AntiqueGold.value.toLong(),
    isEditing: Boolean = false,
    onSave: (content: String, excerpt: String, colorArgb: Long) -> Unit,
    onDismiss: () -> Unit
) {
    var content by remember { mutableStateOf(initialContent) }
    var excerpt by remember { mutableStateOf(initialExcerpt) }
    var selectedColor by remember { mutableStateOf(if (NoteColorOptions.contains(initialColorArgb)) initialColorArgb else NoteColorOptions.first()) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (isEditing) "Edit Note · Page ${pageIndex + 1}" else "Add Note · Page ${pageIndex + 1}") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlinedTextField(
                    value = excerpt,
                    onValueChange = { excerpt = it },
                    label = { Text("Quoted passage (optional)") },
                    maxLines = 2,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = content,
                    onValueChange = { content = it },
                    label = { Text("Your note") },
                    minLines = 3,
                    maxLines = 6,
                    modifier = Modifier.fillMaxWidth().testTag("input_personal_note")
                )
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text("Tag:", style = MaterialTheme.typography.labelMedium)
                    NoteColorOptions.forEach { argb ->
                        Box(
                            modifier = Modifier
                                .size(26.dp)
                                .clip(CircleShape)
                                .background(Color(argb))
                                .border(
                                    if (selectedColor == argb) 2.5.dp else 0.dp,
                                    MaterialTheme.colorScheme.onSurface,
                                    CircleShape
                                )
                                .clickable { selectedColor = argb }
                        )
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = { onSave(content, excerpt, selectedColor) },
                enabled = content.isNotBlank(),
                modifier = Modifier.testTag("btn_save_personal_note")
            ) { Text("Save Note") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}

@Composable
fun JumpToPageDialog(
    currentPage: Int,
    totalPages: Int,
    onJump: (Int) -> Unit,
    onDismiss: () -> Unit
) {
    var input by remember { mutableStateOf("${currentPage + 1}") }
    val parsed = input.toIntOrNull()
    val valid = parsed != null && parsed in 1..totalPages

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Jump to Page") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Enter a page number between 1 and $totalPages.", style = MaterialTheme.typography.bodySmall)
                OutlinedTextField(
                    value = input,
                    onValueChange = { input = it.filter { ch -> ch.isDigit() } },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number, imeAction = ImeAction.Go),
                    keyboardActions = KeyboardActions(onGo = { if (valid) { onJump(parsed!! - 1); onDismiss() } }),
                    label = { Text("Page number") },
                    modifier = Modifier.fillMaxWidth().testTag("input_jump_page")
                )
            }
        },
        confirmButton = {
            Button(
                onClick = { onJump(parsed!! - 1); onDismiss() },
                enabled = valid,
                modifier = Modifier.testTag("btn_confirm_jump_page")
            ) { Text("Go") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}

@Composable
fun PasswordPromptDialog(
    fileName: String,
    errorText: String?,
    onSubmit: (String) -> Unit,
    onCancel: () -> Unit
) {
    var password by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onCancel,
        icon = { Icon(Icons.Filled.Lock, contentDescription = null) },
        title = { Text("Password Required") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("\"$fileName\" is encrypted. Enter its password to read.", style = MaterialTheme.typography.bodyMedium)
                OutlinedTextField(
                    value = password,
                    onValueChange = { password = it },
                    label = { Text("Password") },
                    singleLine = true,
                    visualTransformation = PasswordVisualTransformation(),
                    isError = errorText != null,
                    supportingText = errorText?.let { { Text(it) } },
                    modifier = Modifier.fillMaxWidth().testTag("input_pdf_password")
                )
            }
        },
        confirmButton = {
            Button(onClick = { onSubmit(password) }, enabled = password.isNotEmpty()) { Text("Unlock") }
        },
        dismissButton = { TextButton(onClick = onCancel) { Text("Cancel") } }
    )
}

@Composable
fun ExtractedTextAndOcrDialog(
    result: PageTextResult,
    isRunningOcr: Boolean,
    onCopyText: (String) -> Unit,
    onSaveAsNote: (String) -> Unit,
    onRunOcr: () -> Unit,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Page ${result.pageIndex + 1} Text", modifier = Modifier.weight(1f))
                Surface(
                    color = if (result.isFromOcr) MaterialTheme.colorScheme.secondaryContainer else if (result.isLikelyScanned) MaterialTheme.colorScheme.errorContainer else MaterialTheme.colorScheme.primaryContainer,
                    shape = RoundedCornerShape(8.dp)
                ) {
                    Text(
                        when {
                            result.isFromOcr -> "OCR Text"
                            result.isLikelyScanned -> "Scanned Image"
                            else -> "Searchable PDF"
                        },
                        style = MaterialTheme.typography.labelSmall,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                    )
                }
            }
        },
        text = {
            Column(
                modifier = Modifier.heightIn(max = 360.dp).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                if (result.isLikelyScanned && result.text.isBlank()) {
                    Text(
                        "No embedded text layer was found on this page — it appears to be a scanned image PDF. Run on-device OCR below to recognize selectable text offline.",
                        style = MaterialTheme.typography.bodyMedium
                    )
                } else {
                    SelectionContainer {
                        Text(result.text.ifBlank { "(No text detected)" }, style = MaterialTheme.typography.bodyMedium)
                    }
                }
                if (isRunningOcr) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                        Text("Running on-device ML Kit OCR…", style = MaterialTheme.typography.bodySmall)
                    }
                }
            }
        },
        confirmButton = {
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                if (result.isLikelyScanned || result.text.isBlank()) {
                    Button(onClick = onRunOcr, enabled = !isRunningOcr) {
                        Icon(Icons.Filled.DocumentScanner, null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Run OCR")
                    }
                } else {
                    TextButton(onClick = { onSaveAsNote(result.text.take(280)) }) {
                        Icon(Icons.Filled.NoteAdd, null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Note")
                    }
                    Button(onClick = { onCopyText(result.text) }) {
                        Icon(Icons.Filled.ContentCopy, null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Copy")
                    }
                }
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Close") } }
    )
}

@Composable
fun DocumentInfoDialog(
    metadata: PdfMetadata?,
    fallbackTitle: String,
    fileSizeBytes: Long,
    pageCount: Int,
    isUriBacked: Boolean,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Book Details") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                InfoRow("Title", metadata?.title ?: FileUtils.cleanBookTitle(fallbackTitle))
                InfoRow("Author", metadata?.author?.ifBlank { "Unknown" } ?: "Unknown")
                if (!metadata?.subject.isNullOrBlank()) InfoRow("Subject", metadata!!.subject)
                InfoRow("Pages", "${metadata?.pageCount ?: pageCount}")
                InfoRow("File Size", FileUtils.formatFileSize(metadata?.fileSizeBytes ?: fileSizeBytes))
                InfoRow(
                    "PDF Type",
                    when (metadata?.isTextSearchable) {
                        true -> "Searchable Text PDF"
                        false -> "Scanned Image PDF (OCR available)"
                        null -> "Standard PDF"
                    }
                )
                InfoRow("Storage", if (isUriBacked) "Linked via Scoped Storage (Zero duplication)" else "BookFlow Library")
                InfoRow("Format", metadata?.pdfVersion ?: "PDF")
                InfoRow("Created", metadata?.creationDate ?: "Unknown")
            }
        },
        confirmButton = { Button(onClick = onDismiss) { Text("Done") } }
    )
}

@Composable
private fun InfoRow(label: String, value: String) {
    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(Modifier.width(12.dp))
        Text(value, style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.Medium, maxLines = 2, overflow = TextOverflow.Ellipsis)
    }
}
