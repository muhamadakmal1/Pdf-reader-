package com.example.pdfreader.presentation.favorites

import androidx.compose.foundation.BorderStroke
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ViewList
import androidx.compose.material.icons.filled.DeleteForever
import androidx.compose.material.icons.filled.GridView
import androidx.compose.material.icons.filled.RestoreFromTrash
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.pdfreader.data.database.entity.PdfDocumentEntity
import com.example.pdfreader.domain.model.ViewStyle
import com.example.pdfreader.presentation.common.BookCoverView
import com.example.pdfreader.presentation.common.BookFlowEmptyState
import com.example.pdfreader.presentation.common.BookGridCard
import com.example.pdfreader.presentation.common.BookListRow
import com.example.pdfreader.presentation.common.MoveToCollectionDialog
import com.example.pdfreader.presentation.common.RenameBookDialog
import com.example.pdfreader.presentation.home.LibraryUiState
import com.example.pdfreader.utils.FileUtils
import com.example.ui.theme.EditorialSerifFontFamily
import com.example.ui.theme.LiterarySerifFontFamily

/**
 * BookFlow Favorites & Trash Management Screen.
 */
@Composable
fun FavoritesScreen(
    uiState: LibraryUiState,
    onOpenDocument: (Long) -> Unit,
    onToggleViewStyle: () -> Unit,
    onToggleFavorite: (PdfDocumentEntity) -> Unit,
    onRenameDocument: (PdfDocumentEntity, String) -> Unit,
    onMoveDocument: (Long, Long?) -> Unit,
    onShareDocument: (PdfDocumentEntity) -> Unit,
    onDeleteDocument: (PdfDocumentEntity) -> Unit,
    onRestoreDocument: (Long) -> Unit,
    onPermanentlyDeleteDocument: (PdfDocumentEntity) -> Unit,
    onEmptyTrash: () -> Unit
) {
    var selectedTab by remember { mutableIntStateOf(0) } // 0 = Favorites, 1 = Trash
    var renamingDoc by remember { mutableStateOf<PdfDocumentEntity?>(null) }
    var movingDoc by remember { mutableStateOf<PdfDocumentEntity?>(null) }
    var showEmptyTrashConfirm by remember { mutableStateOf(false) }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .testTag("favorites_screen_list"),
        contentPadding = PaddingValues(bottom = 110.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 20.dp, end = 12.dp, top = 16.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column {
                    Text(
                        text = if (selectedTab == 0) "Favorites" else "Recently Deleted",
                        fontFamily = EditorialSerifFontFamily,
                        fontWeight = FontWeight.Bold,
                        style = MaterialTheme.typography.headlineMedium
                    )
                    Text(
                        text = if (selectedTab == 0) {
                            "${uiState.favoriteDocuments.size} curated book(s)"
                        } else {
                            "${uiState.trashDocuments.size} book(s) in Trash"
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                if (selectedTab == 0) {
                    IconButton(onClick = onToggleViewStyle) {
                        Icon(
                            imageVector = if (uiState.viewStyle == ViewStyle.GRID) {
                                Icons.AutoMirrored.Filled.ViewList
                            } else {
                                Icons.Filled.GridView
                            },
                            contentDescription = "Toggle layout"
                        )
                    }
                } else if (uiState.trashDocuments.isNotEmpty()) {
                    TextButton(
                        onClick = { showEmptyTrashConfirm = true },
                        modifier = Modifier.testTag("btn_empty_trash")
                    ) {
                        Text("Empty Trash", color = MaterialTheme.colorScheme.error)
                    }
                }
            }
        }

        // Segmented Selector: Favorites | Trash
        item {
            SingleChoiceSegmentedButtonRow(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp)
            ) {
                SegmentedButton(
                    selected = selectedTab == 0,
                    onClick = { selectedTab = 0 },
                    shape = SegmentedButtonDefaults.itemShape(index = 0, count = 2),
                    icon = { Icon(Icons.Filled.Star, contentDescription = null, modifier = Modifier.size(16.dp)) },
                    modifier = Modifier.testTag("tab_favorites")
                ) {
                    Text("Favorites (${uiState.favoriteDocuments.size})")
                }
                SegmentedButton(
                    selected = selectedTab == 1,
                    onClick = { selectedTab = 1 },
                    shape = SegmentedButtonDefaults.itemShape(index = 1, count = 2),
                    icon = { Icon(Icons.Outlined.DeleteOutline, contentDescription = null, modifier = Modifier.size(16.dp)) },
                    modifier = Modifier.testTag("tab_trash")
                ) {
                    Text("Trash (${uiState.trashDocuments.size})")
                }
            }
        }

        if (selectedTab == 0) {
            if (uiState.favoriteDocuments.isEmpty()) {
                item {
                    BookFlowEmptyState(
                        title = "No favorite books yet",
                        subtitle = "Tap the star icon on any book cover to keep your treasured reads right at your fingertips."
                    )
                }
            } else if (uiState.viewStyle == ViewStyle.GRID) {
                val rows = uiState.favoriteDocuments.chunked(2)
                items(rows, key = { row -> row.joinToString("_") { it.id.toString() } }) { pair ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 20.dp),
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        pair.forEach { doc ->
                            BookGridCard(
                                document = doc,
                                isMissing = uiState.missingDocumentIds.contains(doc.id),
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
                items(uiState.favoriteDocuments, key = { it.id }) { doc ->
                    Box(modifier = Modifier.padding(horizontal = 20.dp)) {
                        BookListRow(
                            document = doc,
                            isMissing = uiState.missingDocumentIds.contains(doc.id),
                            onOpen = { onOpenDocument(doc.id) },
                            onToggleFavorite = { onToggleFavorite(doc) },
                            onRename = { renamingDoc = doc },
                            onMoveToCollection = { movingDoc = doc },
                            onShare = { onShareDocument(doc) },
                            onDelete = { onDeleteDocument(doc) }
                        )
                    }
                }
            }
        } else {
            if (uiState.trashDocuments.isEmpty()) {
                item {
                    BookFlowEmptyState(
                        title = "Trash is empty",
                        subtitle = "Removed books appear here so you can restore them anytime or clear them permanently."
                    )
                }
            } else {
                items(uiState.trashDocuments, key = { it.id }) { doc ->
                    TrashBookRow(
                        document = doc,
                        onRestore = { onRestoreDocument(doc.id) },
                        onDeleteForever = { onPermanentlyDeleteDocument(doc) },
                        modifier = Modifier.padding(horizontal = 20.dp)
                    )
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

    if (showEmptyTrashConfirm) {
        AlertDialog(
            onDismissRequest = { showEmptyTrashConfirm = false },
            title = { Text("Empty Trash?") },
            text = {
                Text("This permanently removes ${uiState.trashDocuments.size} book(s) from BookFlow along with their bookmarks and notes.")
            },
            confirmButton = {
                Button(
                    onClick = {
                        onEmptyTrash()
                        showEmptyTrashConfirm = false
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error)
                ) { Text("Empty Trash") }
            },
            dismissButton = {
                TextButton(onClick = { showEmptyTrashConfirm = false }) { Text("Cancel") }
            }
        )
    }
}

@Composable
private fun TrashBookRow(
    document: PdfDocumentEntity,
    onRestore: () -> Unit,
    onDeleteForever: () -> Unit,
    modifier: Modifier = Modifier
) {
    val cleanTitle = remember(document.displayName) { FileUtils.cleanBookTitle(document.displayName) }
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLowest,
        border = BorderStroke(0.75.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier.padding(12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            BookCoverView(
                document = document,
                modifier = Modifier.width(48.dp).height(66.dp)
            )
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = cleanTitle,
                    fontFamily = LiterarySerifFontFamily,
                    fontWeight = FontWeight.SemiBold,
                    style = MaterialTheme.typography.titleSmall,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = "${document.pageCount} pages · ${FileUtils.formatFileSize(document.fileSizeBytes)}",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            IconButton(
                onClick = onRestore,
                modifier = Modifier.testTag("btn_restore_${document.id}")
            ) {
                Icon(
                    Icons.Filled.RestoreFromTrash,
                    contentDescription = "Restore book",
                    tint = MaterialTheme.colorScheme.primary
                )
            }
            IconButton(
                onClick = onDeleteForever,
                modifier = Modifier.testTag("btn_delete_forever_${document.id}")
            ) {
                Icon(
                    Icons.Filled.DeleteForever,
                    contentDescription = "Delete permanently",
                    tint = MaterialTheme.colorScheme.error
                )
            }
        }
    }
}
