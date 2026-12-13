package com.example.pdfreader.presentation.files

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.material.icons.automirrored.filled.Sort
import androidx.compose.material.icons.automirrored.filled.ViewList
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.CheckBox
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.CreateNewFolder
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.DriveFileMove
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.GridView
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.SelectAll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.pdfreader.data.database.entity.FolderEntity
import com.example.pdfreader.data.database.entity.PdfDocumentEntity
import com.example.pdfreader.domain.model.SortDirection
import com.example.pdfreader.domain.model.SortOption
import com.example.pdfreader.domain.model.ViewStyle
import com.example.pdfreader.presentation.common.BookFlowEmptyState
import com.example.pdfreader.presentation.common.BookGridCard
import com.example.pdfreader.presentation.common.BookListRow
import com.example.pdfreader.presentation.common.CreateCollectionDialog
import com.example.pdfreader.presentation.common.MoveToCollectionDialog
import com.example.pdfreader.presentation.common.RenameBookDialog
import com.example.pdfreader.presentation.home.LibraryUiState
import com.example.ui.theme.EditorialSerifFontFamily

/**
 * BookFlow Library & Collections Screen.
 * Supports custom collections/folders, search, multi-criterion sorting,
 * hardcover Grid and List views, and multi-select batch organization.
 */
@Composable
fun FilesScreen(
    uiState: LibraryUiState,
    documentsInCurrentFolder: List<PdfDocumentEntity>,
    onOpenDocument: (Long) -> Unit,
    onImportPdf: () -> Unit,
    onSearchChange: (String) -> Unit,
    onOpenFolder: (Long?) -> Unit,
    onCreateFolder: (String, Long) -> Unit,
    onDeleteFolder: (FolderEntity) -> Unit,
    onSortSelected: (SortOption) -> Unit,
    onToggleViewStyle: () -> Unit,
    onToggleSelection: (Long) -> Unit,
    onSelectAll: (List<Long>) -> Unit,
    onClearSelection: () -> Unit,
    onDeleteSelected: () -> Unit,
    onMoveSelectedToFolder: (Long?) -> Unit,
    onToggleFavorite: (PdfDocumentEntity) -> Unit,
    onRenameDocument: (PdfDocumentEntity, String) -> Unit,
    onMoveDocument: (Long, Long?) -> Unit,
    onShareDocument: (PdfDocumentEntity) -> Unit,
    onDeleteDocument: (PdfDocumentEntity) -> Unit
) {
    var showCreateCollection by remember { mutableStateOf(false) }
    var sortMenuExpanded by remember { mutableStateOf(false) }
    var renamingDoc by remember { mutableStateOf<PdfDocumentEntity?>(null) }
    var movingDoc by remember { mutableStateOf<PdfDocumentEntity?>(null) }
    var showBatchMoveDialog by remember { mutableStateOf(false) }
    var deletingCollection by remember { mutableStateOf<FolderEntity?>(null) }

    val activeCollection = remember(uiState.folders, uiState.currentFolderId) {
        uiState.folders.firstOrNull { it.id == uiState.currentFolderId }
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .testTag("library_screen_list"),
        contentPadding = PaddingValues(bottom = 110.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        // Header or Multi-Select Action Bar
        item {
            if (uiState.isSelectionMode) {
                Surface(
                    color = MaterialTheme.colorScheme.primaryContainer,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            IconButton(onClick = onClearSelection) {
                                Icon(Icons.Filled.Close, contentDescription = "Clear selection")
                            }
                            Text(
                                text = "${uiState.selectedIds.size} selected",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            IconButton(
                                onClick = { onSelectAll(documentsInCurrentFolder.map { it.id }) }
                            ) {
                                Icon(Icons.Filled.SelectAll, contentDescription = "Select all")
                            }
                            IconButton(onClick = { showBatchMoveDialog = true }) {
                                Icon(Icons.Filled.DriveFileMove, contentDescription = "Move selected")
                            }
                            IconButton(onClick = onDeleteSelected) {
                                Icon(
                                    Icons.Filled.Delete,
                                    contentDescription = "Delete selected",
                                    tint = MaterialTheme.colorScheme.error
                                )
                            }
                        }
                    }
                }
            } else {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 20.dp, end = 12.dp, top = 16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = activeCollection?.name ?: "My Library",
                            fontFamily = EditorialSerifFontFamily,
                            fontWeight = FontWeight.Bold,
                            style = MaterialTheme.typography.headlineMedium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = "${documentsInCurrentFolder.size} book(s) · Sorted by ${uiState.sortOption.label}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        IconButton(
                            onClick = { showCreateCollection = true },
                            modifier = Modifier.testTag("btn_new_collection")
                        ) {
                            Icon(Icons.Filled.CreateNewFolder, contentDescription = "New collection")
                        }
                        IconButton(
                            onClick = onToggleViewStyle,
                            modifier = Modifier.testTag("btn_library_toggle_view")
                        ) {
                            Icon(
                                imageVector = if (uiState.viewStyle == ViewStyle.GRID) {
                                    Icons.AutoMirrored.Filled.ViewList
                                } else {
                                    Icons.Filled.GridView
                                },
                                contentDescription = "Toggle grid or list view"
                            )
                        }
                        Box {
                            IconButton(
                                onClick = { sortMenuExpanded = true },
                                modifier = Modifier.testTag("btn_library_sort")
                            ) {
                                Icon(Icons.AutoMirrored.Filled.Sort, contentDescription = "Sort books")
                            }
                            DropdownMenu(
                                expanded = sortMenuExpanded,
                                onDismissRequest = { sortMenuExpanded = false }
                            ) {
                                SortOption.entries.forEach { opt ->
                                    val isCurrent = uiState.sortOption == opt
                                    val dirArrow = if (isCurrent) {
                                        if (uiState.sortDirection == SortDirection.ASCENDING) " ↑" else " ↓"
                                    } else ""
                                    DropdownMenuItem(
                                        text = {
                                            Text(
                                                text = "${opt.label}$dirArrow",
                                                fontWeight = if (isCurrent) FontWeight.Bold else FontWeight.Normal
                                            )
                                        },
                                        trailingIcon = if (isCurrent) {
                                            { Icon(Icons.Filled.Check, null, modifier = Modifier.size(16.dp)) }
                                        } else null,
                                        onClick = {
                                            sortMenuExpanded = false
                                            onSortSelected(opt)
                                        }
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        // Search Field
        item {
            OutlinedTextField(
                value = uiState.searchQuery,
                onValueChange = onSearchChange,
                placeholder = { Text("Filter by title or author…") },
                leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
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
                    focusedContainerColor = MaterialTheme.colorScheme.surfaceContainerLowest,
                    unfocusedContainerColor = MaterialTheme.colorScheme.surfaceContainerLowest,
                    focusedBorderColor = MaterialTheme.colorScheme.primary,
                    unfocusedBorderColor = MaterialTheme.colorScheme.outlineVariant
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp)
                    .testTag("library_search_field")
            )
        }

        // Collections Strip
        item {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = "Collections",
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    if (activeCollection != null) {
                        TextButton(
                            onClick = { deletingCollection = activeCollection },
                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp)
                        ) {
                            Text(
                                "Delete Collection",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.error
                            )
                        }
                    }
                }

                LazyRow(
                    contentPadding = PaddingValues(horizontal = 20.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    item {
                        FilterChip(
                            selected = uiState.currentFolderId == null,
                            onClick = { onOpenFolder(null) },
                            label = { Text("All Books (${uiState.allDocuments.size})") },
                            modifier = Modifier.testTag("chip_collection_all")
                        )
                    }
                    items(uiState.folders, key = { it.id }) { folder ->
                        val count = uiState.allDocuments.count { it.folderId == folder.id }
                        FilterChip(
                            selected = uiState.currentFolderId == folder.id,
                            onClick = { onOpenFolder(folder.id) },
                            leadingIcon = {
                                Box(
                                    modifier = Modifier
                                        .size(10.dp)
                                        .clip(CircleShape)
                                        .background(Color(folder.colorHex))
                                )
                            },
                            label = { Text("${folder.name} ($count)") },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = MaterialTheme.colorScheme.primaryContainer
                            ),
                            modifier = Modifier.testTag("chip_collection_${folder.id}")
                        )
                    }
                    item {
                        OutlinedButton(
                            onClick = { showCreateCollection = true },
                            shape = RoundedCornerShape(10.dp),
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                            modifier = Modifier.height(36.dp)
                        ) {
                            Icon(Icons.Filled.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("New", style = MaterialTheme.typography.labelMedium)
                        }
                    }
                }
            }
        }

        // Batch Selection Hint Strip (if books exist and not in selection mode)
        if (documentsInCurrentFolder.isNotEmpty() && !uiState.isSelectionMode) {
            item {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = if (activeCollection != null) "Books in ${activeCollection.name}" else "Shelf",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold
                    )
                    TextButton(
                        onClick = { onToggleSelection(documentsInCurrentFolder.first().id) },
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp)
                    ) {
                        Icon(Icons.Filled.CheckBox, null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Select", style = MaterialTheme.typography.labelMedium)
                    }
                }
            }
        }

        // Books Catalog (Grid or List)
        if (documentsInCurrentFolder.isEmpty()) {
            item {
                BookFlowEmptyState(
                    title = if (activeCollection != null) "This collection is empty" else "Your shelf is waiting",
                    subtitle = if (activeCollection != null) {
                        "Import PDFs directly here or move existing books into ${activeCollection.name}."
                    } else {
                        "Import PDF books from your device to begin building your personal reading library."
                    },
                    actionLabel = "Import PDF Books",
                    onAction = onImportPdf
                )
            }
        } else if (uiState.viewStyle == ViewStyle.GRID) {
            val rows = documentsInCurrentFolder.chunked(2)
            items(rows, key = { row -> row.joinToString("_") { it.id.toString() } }) { pair ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    pair.forEach { doc ->
                        val selected = uiState.selectedIds.contains(doc.id)
                        BookGridCard(
                            document = doc,
                            isMissing = uiState.missingDocumentIds.contains(doc.id),
                            isSelected = selected,
                            onOpen = {
                                if (uiState.isSelectionMode) onToggleSelection(doc.id)
                                else onOpenDocument(doc.id)
                            },
                            onToggleFavorite = { onToggleFavorite(doc) },
                            onRename = { renamingDoc = doc },
                            onMoveToCollection = { movingDoc = doc },
                            onShare = { onShareDocument(doc) },
                            onDelete = { onDeleteDocument(doc) },
                            modifier = Modifier.weight(1f)
                        )
                    }
                    if (pair.size == 1) {
                        Spacer(Modifier.weight(1f))
                    }
                }
            }
        } else {
            items(documentsInCurrentFolder, key = { it.id }) { doc ->
                val selected = uiState.selectedIds.contains(doc.id)
                Box(modifier = Modifier.padding(horizontal = 20.dp)) {
                    BookListRow(
                        document = doc,
                        isMissing = uiState.missingDocumentIds.contains(doc.id),
                        isSelected = selected,
                        onOpen = {
                            if (uiState.isSelectionMode) onToggleSelection(doc.id)
                            else onOpenDocument(doc.id)
                        },
                        onToggleFavorite = { onToggleFavorite(doc) },
                        onRename = { renamingDoc = doc },
                        onMoveToCollection = { movingDoc = doc },
                        onShare = { onShareDocument(doc) },
                        onDelete = { onDeleteDocument(doc) }
                    )
                }
            }
        }
    }

    if (showCreateCollection) {
        CreateCollectionDialog(
            onCreate = { name, colorHex -> onCreateFolder(name, colorHex) },
            onDismiss = { showCreateCollection = false }
        )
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

    if (showBatchMoveDialog) {
        MoveToCollectionDialog(
            folders = uiState.folders,
            currentFolderId = uiState.currentFolderId,
            onSelectFolder = { folderId -> onMoveSelectedToFolder(folderId) },
            onDismiss = { showBatchMoveDialog = false }
        )
    }

    deletingCollection?.let { folder ->
        AlertDialog(
            onDismissRequest = { deletingCollection = null },
            title = { Text("Delete Collection?") },
            text = {
                Text("Books inside \"${folder.name}\" will remain safely in your library under All Books.")
            },
            confirmButton = {
                Button(
                    onClick = {
                        onDeleteFolder(folder)
                        deletingCollection = null
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error)
                ) { Text("Delete") }
            },
            dismissButton = {
                TextButton(onClick = { deletingCollection = null }) { Text("Cancel") }
            }
        )
    }
}
