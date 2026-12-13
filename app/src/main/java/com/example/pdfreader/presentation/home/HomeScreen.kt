package com.example.pdfreader.presentation.home

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.MenuBook
import androidx.compose.material.icons.automirrored.filled.ViewList
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.BarChart
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.GridView
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.LocalFireDepartment
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.pdfreader.data.database.entity.PdfDocumentEntity
import com.example.pdfreader.domain.model.SortOption
import com.example.pdfreader.domain.model.ViewStyle
import com.example.pdfreader.presentation.common.BookCoverView
import com.example.pdfreader.presentation.common.BookFlowEmptyState
import com.example.pdfreader.presentation.common.BookGridCard
import com.example.pdfreader.presentation.common.BookListRow
import com.example.pdfreader.presentation.common.MoveToCollectionDialog
import com.example.pdfreader.presentation.common.RenameBookDialog
import com.example.pdfreader.utils.FileUtils
import com.example.ui.theme.AntiqueGold
import com.example.ui.theme.EditorialSerifFontFamily
import com.example.ui.theme.LiterarySerifFontFamily

@Composable
fun HomeScreen(
    uiState: LibraryUiState,
    onOpenDocument: (Long) -> Unit,
    onImportPdf: () -> Unit,
    onSearchChange: (String) -> Unit,
    onSortSelected: (SortOption) -> Unit,
    onToggleViewStyle: () -> Unit,
    onToggleFavoritesFilter: () -> Unit,
    onToggleFavorite: (PdfDocumentEntity) -> Unit,
    onRenameDocument: (PdfDocumentEntity, String) -> Unit,
    onCopyDocument: (PdfDocumentEntity) -> Unit,
    onMoveDocument: (Long, Long?) -> Unit,
    onShareDocument: (PdfDocumentEntity) -> Unit,
    onDeleteDocument: (PdfDocumentEntity) -> Unit,
    onNavigateToLibrary: () -> Unit,
    onNavigateToFavorites: () -> Unit,
    onNavigateToStatistics: () -> Unit
) {
    var renamingDoc by remember { mutableStateOf<PdfDocumentEntity?>(null) }
    var movingDoc by remember { mutableStateOf<PdfDocumentEntity?>(null) }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background),
        contentPadding = PaddingValues(bottom = 104.dp),
        verticalArrangement = Arrangement.spacedBy(22.dp)
    ) {
        // 1. BookFlow Editorial Brand Header
        item(key = "header") {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp)
                    .padding(top = 18.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Image(
                        painter = painterResource(id = R.drawable.img_bookflow_icon_clean),
                        contentDescription = "BookFlow logo",
                        contentScale = ContentScale.Crop,
                        modifier = Modifier
                            .size(40.dp)
                            .clip(RoundedCornerShape(11.dp))
                    )
                    Column {
                        Text(
                            text = "BookFlow",
                            fontFamily = EditorialSerifFontFamily,
                            fontWeight = FontWeight.Bold,
                            style = MaterialTheme.typography.headlineLarge,
                            color = MaterialTheme.colorScheme.onBackground
                        )
                        Text(
                            text = "${uiState.allDocuments.size} ${if (uiState.allDocuments.size == 1) "book" else "books"} in your library",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }

                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    IconButton(
                        onClick = onToggleViewStyle,
                        modifier = Modifier.testTag("btn_home_toggle_view")
                    ) {
                        Icon(
                            if (uiState.viewStyle == ViewStyle.GRID) Icons.AutoMirrored.Filled.ViewList else Icons.Filled.GridView,
                            contentDescription = "Toggle grid or list view"
                        )
                    }
                    Surface(
                        onClick = onImportPdf,
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.primaryContainer,
                        modifier = Modifier.testTag("btn_home_import_header")
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Icon(Icons.Filled.Add, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(18.dp))
                            Text("Import", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onPrimaryContainer)
                        }
                    }
                }
            }
        }

        // 2. Refined Search Bar
        item(key = "search") {
            OutlinedTextField(
                value = uiState.searchQuery,
                onValueChange = onSearchChange,
                placeholder = { Text("Search books by title or author…") },
                leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant) },
                trailingIcon = {
                    if (uiState.searchQuery.isNotEmpty()) {
                        IconButton(onClick = { onSearchChange("") }) {
                            Icon(Icons.Filled.Close, contentDescription = "Clear search")
                        }
                    }
                },
                singleLine = true,
                shape = RoundedCornerShape(16.dp),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedContainerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                    unfocusedContainerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                    focusedBorderColor = MaterialTheme.colorScheme.primary,
                    unfocusedBorderColor = MaterialTheme.colorScheme.outlineVariant
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp)
                    .testTag("input_home_search")
            )
        }

        if (uiState.allDocuments.isEmpty() && uiState.searchQuery.isBlank()) {
            item(key = "empty_library") {
                BookFlowEmptyState(
                    title = "Begin Your Reading Sanctuary",
                    subtitle = "Import PDF books directly from your device without duplicating large files.",
                    actionLabel = "Import Your First Book",
                    onAction = onImportPdf
                )
            }
        } else {
            // 3. Continue Reading Hero Card (when not actively filtering search)
            val heroBook = uiState.continueReadingBook
            if (heroBook != null && uiState.searchQuery.isBlank()) {
                item(key = "continue_reading") {
                    ContinueReadingHeroCard(
                        book = heroBook,
                        isMissing = heroBook.id in uiState.missingDocumentIds,
                        onContinue = { onOpenDocument(heroBook.id) },
                        modifier = Modifier.padding(horizontal = 20.dp)
                    )
                }
            }

            // 4. Compact Reading Statistics Strip
            if (uiState.searchQuery.isBlank()) {
                item(key = "stats_strip") {
                    ReadingStatsQuickStrip(
                        streakDays = uiState.analytics.currentStreakDays,
                        pagesToday = uiState.analytics.pagesReadToday,
                        totalReadingSeconds = uiState.analytics.totalReadingSeconds,
                        onOpenStats = onNavigateToStatistics,
                        modifier = Modifier.padding(horizontal = 20.dp)
                    )
                }
            }

            // 5. Recently Opened Horizontal Hardcover Shelf
            if (uiState.recentDocuments.isNotEmpty() && uiState.searchQuery.isBlank()) {
                item(key = "recently_opened") {
                    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        SectionHeaderRow(
                            title = "Recently Opened",
                            actionLabel = "Library",
                            onAction = onNavigateToLibrary
                        )
                        LazyRow(
                            contentPadding = PaddingValues(horizontal = 20.dp),
                            horizontalArrangement = Arrangement.spacedBy(14.dp)
                        ) {
                            items(uiState.recentDocuments, key = { "recent_${it.id}" }) { doc ->
                                BookGridCard(
                                    document = doc,
                                    isMissing = doc.id in uiState.missingDocumentIds,
                                    onOpen = { onOpenDocument(doc.id) },
                                    onToggleFavorite = { onToggleFavorite(doc) },
                                    onRename = { renamingDoc = doc },
                                    onMoveToCollection = { movingDoc = doc },
                                    onShare = { onShareDocument(doc) },
                                    onDelete = { onDeleteDocument(doc) },
                                    modifier = Modifier.width(154.dp)
                                )
                            }
                        }
                    }
                }
            }

            // 6. Recently Added Shelf
            if (uiState.recentlyAddedDocuments.size > 1 && uiState.searchQuery.isBlank()) {
                item(key = "recently_added") {
                    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        SectionHeaderRow(
                            title = "Recently Added",
                            actionLabel = if (uiState.favoriteDocuments.isNotEmpty()) "Favorites (${uiState.favoriteDocuments.size})" else null,
                            onAction = if (uiState.favoriteDocuments.isNotEmpty()) onNavigateToFavorites else null
                        )
                        LazyRow(
                            contentPadding = PaddingValues(horizontal = 20.dp),
                            horizontalArrangement = Arrangement.spacedBy(14.dp)
                        ) {
                            items(uiState.recentlyAddedDocuments, key = { "added_${it.id}" }) { doc ->
                                BookGridCard(
                                    document = doc,
                                    isMissing = doc.id in uiState.missingDocumentIds,
                                    onOpen = { onOpenDocument(doc.id) },
                                    onToggleFavorite = { onToggleFavorite(doc) },
                                    onRename = { renamingDoc = doc },
                                    onMoveToCollection = { movingDoc = doc },
                                    onShare = { onShareDocument(doc) },
                                    onDelete = { onDeleteDocument(doc) },
                                    modifier = Modifier.width(146.dp)
                                )
                            }
                        }
                    }
                }
            }

            // 7. My Library Section (Grid or List)
            item(key = "library_header") {
                SectionHeaderRow(
                    title = if (uiState.searchQuery.isBlank()) "My Library" else "Search Results (${uiState.allDocuments.size})",
                    actionLabel = "See All",
                    onAction = onNavigateToLibrary
                )
            }

            if (uiState.allDocuments.isEmpty()) {
                item(key = "no_search_results") {
                    Text(
                        text = "No books match \"${uiState.searchQuery}\".",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 20.dp)
                    )
                }
            } else if (uiState.viewStyle == ViewStyle.GRID) {
                val rows = uiState.allDocuments.take(8).chunked(2)
                items(rows.size, key = { "grid_row_$it" }) { rowIdx ->
                    val pair = rows[rowIdx]
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 20.dp),
                        horizontalArrangement = Arrangement.spacedBy(14.dp)
                    ) {
                        pair.forEach { doc ->
                            BookGridCard(
                                document = doc,
                                isMissing = doc.id in uiState.missingDocumentIds,
                                onOpen = { onOpenDocument(doc.id) },
                                onToggleFavorite = { onToggleFavorite(doc) },
                                onRename = { renamingDoc = doc },
                                onMoveToCollection = { movingDoc = doc },
                                onShare = { onShareDocument(doc) },
                                onDelete = { onDeleteDocument(doc) },
                                modifier = Modifier.weight(1f)
                            )
                        }
                        if (pair.size == 1) Spacer(Modifier.weight(1f))
                    }
                }
            } else {
                items(uiState.allDocuments.take(10), key = { "list_${it.id}" }) { doc ->
                    BookListRow(
                        document = doc,
                        isMissing = doc.id in uiState.missingDocumentIds,
                        onOpen = { onOpenDocument(doc.id) },
                        onToggleFavorite = { onToggleFavorite(doc) },
                        onRename = { renamingDoc = doc },
                        onMoveToCollection = { movingDoc = doc },
                        onShare = { onShareDocument(doc) },
                        onDelete = { onDeleteDocument(doc) },
                        modifier = Modifier.padding(horizontal = 20.dp)
                    )
                }
            }

            // 8. Reading History Timeline
            if (uiState.recentActivity.isNotEmpty() && uiState.searchQuery.isBlank()) {
                item(key = "reading_history") {
                    Column(
                        modifier = Modifier.padding(horizontal = 20.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Icon(Icons.Filled.History, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(18.dp))
                            Text("Reading History", style = MaterialTheme.typography.titleLarge)
                        }
                        Surface(
                            shape = RoundedCornerShape(16.dp),
                            color = MaterialTheme.colorScheme.surfaceContainerLow,
                            border = BorderStroke(0.75.dp, MaterialTheme.colorScheme.outlineVariant)
                        ) {
                            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                uiState.recentActivity.take(5).forEach { act ->
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                FileUtils.cleanBookTitle(act.documentName),
                                                style = MaterialTheme.typography.titleSmall,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                            Text(
                                                "${act.actionType.lowercase().replaceFirstChar { it.uppercase() }} · ${act.details}",
                                                style = MaterialTheme.typography.bodySmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }
                                        Text(
                                            FileUtils.formatDate(act.timestamp),
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    renamingDoc?.let { doc ->
        RenameBookDialog(
            currentName = doc.displayName,
            onConfirm = { newName -> onRenameDocument(doc, newName) },
            onDismiss = { renamingDoc = null }
        )
    }

    movingDoc?.let { doc ->
        MoveToCollectionDialog(
            folders = uiState.folders,
            currentFolderId = doc.folderId,
            onSelectFolder = { folderId -> onMoveDocument(doc.id, folderId) },
            onDismiss = { movingDoc = null }
        )
    }
}

@Composable
private fun ContinueReadingHeroCard(
    book: PdfDocumentEntity,
    isMissing: Boolean,
    onContinue: () -> Unit,
    modifier: Modifier = Modifier
) {
    val cleanTitle = remember(book.displayName) { FileUtils.cleanBookTitle(book.displayName) }
    val pct = (book.readingProgress * 100f).toInt().coerceIn(0, 100)

    Surface(
        onClick = onContinue,
        shape = RoundedCornerShape(22.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        shadowElevation = 3.dp,
        modifier = modifier
            .fillMaxWidth()
            .testTag("card_continue_reading")
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .background(
                    Brush.linearGradient(
                        colors = listOf(
                            MaterialTheme.colorScheme.surfaceContainerLow,
                            MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.42f)
                        )
                    )
                )
                .padding(18.dp)
        ) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(16.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                BookCoverView(
                    document = book,
                    modifier = Modifier
                        .width(96.dp)
                        .height(136.dp)
                )

                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        text = "CONTINUE READING",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary
                    )
                    Text(
                        text = cleanTitle,
                        fontFamily = LiterarySerifFontFamily,
                        fontWeight = FontWeight.Bold,
                        style = MaterialTheme.typography.headlineSmall,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                    if (book.author.isNotBlank()) {
                        Text(
                            text = book.author,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }

                    Spacer(Modifier.height(2.dp))
                    LinearProgressIndicator(
                        progress = { book.readingProgress.coerceIn(0f, 1f) },
                        color = AntiqueGold,
                        trackColor = MaterialTheme.colorScheme.surfaceVariant,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(5.dp)
                            .clip(CircleShape)
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = "Page ${book.lastPageRead + 1} of ${book.pageCount.coerceAtLeast(1)}",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Text(
                            text = "$pct%",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.primary,
                            fontWeight = FontWeight.SemiBold
                        )
                    }

                    Button(
                        onClick = onContinue,
                        shape = RoundedCornerShape(12.dp),
                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp),
                        modifier = Modifier.padding(top = 4.dp)
                    ) {
                        Icon(Icons.AutoMirrored.Filled.MenuBook, null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(if (isMissing) "Relink Book" else if (book.lastPageRead > 0) "Resume" else "Start Reading")
                    }
                }
            }
        }
    }
}

@Composable
private fun ReadingStatsQuickStrip(
    streakDays: Int,
    pagesToday: Int,
    totalReadingSeconds: Long,
    onOpenStats: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        onClick = onOpenStats,
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(0.75.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = modifier
            .fillMaxWidth()
            .testTag("card_home_reading_stats")
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 14.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            QuickMetricPill(
                icon = Icons.Filled.LocalFireDepartment,
                value = "${streakDays}d",
                label = "Streak",
                tint = AntiqueGold
            )
            QuickMetricPill(
                icon = Icons.AutoMirrored.Filled.MenuBook,
                value = "$pagesToday",
                label = "Pages Today",
                tint = MaterialTheme.colorScheme.primary
            )
            QuickMetricPill(
                icon = Icons.Filled.Schedule,
                value = FileUtils.formatReadingDuration(totalReadingSeconds),
                label = "Read Time",
                tint = MaterialTheme.colorScheme.tertiary
            )
            Icon(Icons.Filled.BarChart, contentDescription = "Open statistics", tint = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun QuickMetricPill(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    value: String,
    label: String,
    tint: Color
) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Box(
            modifier = Modifier
                .size(34.dp)
                .clip(CircleShape)
                .background(tint.copy(alpha = 0.14f)),
            contentAlignment = Alignment.Center
        ) {
            Icon(icon, null, tint = tint, modifier = Modifier.size(18.dp))
        }
        Column {
            Text(value, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun SectionHeaderRow(
    title: String,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(title, style = MaterialTheme.typography.titleLarge)
        if (actionLabel != null && onAction != null) {
            TextButton(onClick = onAction) {
                Text(actionLabel, style = MaterialTheme.typography.labelLarge)
            }
        }
    }
}
