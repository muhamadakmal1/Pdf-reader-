package com.example.pdfreader.presentation.common

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.DriveFileMove
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.outlined.StarBorder
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.example.R
import com.example.pdfreader.data.database.entity.FolderEntity
import com.example.pdfreader.data.database.entity.PdfDocumentEntity
import com.example.pdfreader.utils.FileUtils
import com.example.ui.theme.AntiqueGold
import com.example.ui.theme.EditorialSerifFontFamily
import com.example.ui.theme.LiterarySerifFontFamily
import java.io.File
import kotlin.math.abs

private val HardcoverClothPalette = listOf(
    Color(0xFF4A3326), // Saddle Espresso
    Color(0xFF3E4E3F), // Library Sage
    Color(0xFF5A2B2B), // Oxblood Linen
    Color(0xFF2D3C4E), // Classic Navy Cloth
    Color(0xFF6B5335), // Antique Ochre
    Color(0xFF3A3532)  // Warm Charcoal
)

val CollectionColorPalette = listOf(
    0xFF7A4B2AL, // Saddle Brown
    0xFF8C6B32L, // Antique Gold
    0xFF566B57L, // Library Sage
    0xFF8E3B3BL, // Oxblood Crimson
    0xFF445D75L, // Slate Ink
    0xFF6A5372L  // Plum Cloth
)

/**
 * Tactile hardcover PDF cover renderer with subtle 3D spine crease highlight & shadow,
 * or a bespoke linen hardcover placeholder when the PDF cover is unavailable/locked.
 */
@Composable
fun BookCoverView(
    document: PdfDocumentEntity,
    modifier: Modifier = Modifier
) {
    val thumbFile = remember(document.thumbnailPath) {
        document.thumbnailPath?.let { File(it) }?.takeIf { it.exists() }
    }
    val clothColor = remember(document.displayName) {
        HardcoverClothPalette[abs(document.displayName.hashCode()) % HardcoverClothPalette.size]
    }
    val cleanTitle = remember(document.displayName) { FileUtils.cleanBookTitle(document.displayName) }

    val coverShape = RoundedCornerShape(topStart = 4.dp, bottomStart = 4.dp, topEnd = 10.dp, bottomEnd = 10.dp)

    Box(
        modifier = modifier
            .shadow(elevation = 6.dp, shape = coverShape, clip = false)
            .clip(coverShape)
            .background(clothColor)
            .border(0.6.dp, Color.Black.copy(alpha = 0.18f), coverShape)
    ) {
        if (thumbFile != null) {
            AsyncImage(
                model = thumbFile,
                contentDescription = "Cover of $cleanTitle",
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
        } else {
            // Generated Hardcover Linen Placeholder Cover
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.verticalGradient(
                            colors = listOf(clothColor, clothColor.copy(alpha = 0.82f))
                        )
                    )
                    .padding(start = 14.dp, end = 10.dp, top = 12.dp, bottom = 12.dp)
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .border(0.8.dp, AntiqueGold.copy(alpha = 0.55f), RoundedCornerShape(3.dp))
                        .padding(8.dp)
                ) {
                    Column(
                        modifier = Modifier.fillMaxSize(),
                        verticalArrangement = Arrangement.SpaceBetween,
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Text(
                            text = if (document.isPasswordProtected) "LOCKED" else "PDF EDITION",
                            style = MaterialTheme.typography.labelSmall,
                            color = AntiqueGold.copy(alpha = 0.9f),
                            maxLines = 1
                        )
                        Text(
                            text = cleanTitle,
                            fontFamily = EditorialSerifFontFamily,
                            fontWeight = FontWeight.Bold,
                            style = MaterialTheme.typography.titleMedium,
                            color = Color(0xFFFAF5EC),
                            textAlign = TextAlign.Center,
                            maxLines = 4,
                            overflow = TextOverflow.Ellipsis
                        )
                        if (document.author.isNotBlank()) {
                            Text(
                                text = document.author,
                                fontFamily = LiterarySerifFontFamily,
                                fontStyle = FontStyle.Italic,
                                style = MaterialTheme.typography.labelSmall,
                                color = Color(0xFFE5DAC8),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        } else {
                            Box(
                                modifier = Modifier
                                    .width(24.dp)
                                    .height(1.5.dp)
                                    .background(AntiqueGold.copy(alpha = 0.7f))
                            )
                        }
                    }
                }
            }
        }

        // Authentic physical hardcover book-spine groove along left edge
        Box(
            modifier = Modifier
                .align(Alignment.CenterStart)
                .fillMaxHeight()
                .width(10.dp)
                .background(
                    Brush.horizontalGradient(
                        colors = listOf(
                            Color.Black.copy(alpha = 0.34f),
                            Color.White.copy(alpha = 0.18f),
                            Color.Black.copy(alpha = 0.14f),
                            Color.Transparent
                        )
                    )
                )
        )

        if (document.isPasswordProtected) {
            Surface(
                color = Color(0xCC211B16),
                shape = CircleShape,
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(6.dp)
            ) {
                Icon(
                    Icons.Filled.Lock,
                    contentDescription = "Password protected",
                    tint = AntiqueGold,
                    modifier = Modifier.padding(4.dp).size(12.dp)
                )
            }
        }
    }
}

@Composable
fun BookGridCard(
    document: PdfDocumentEntity,
    isMissing: Boolean,
    onOpen: () -> Unit,
    onToggleFavorite: () -> Unit,
    onRename: () -> Unit,
    onMoveToCollection: () -> Unit,
    onShare: () -> Unit,
    onDelete: () -> Unit,
    modifier: Modifier = Modifier,
    isSelected: Boolean = false
) {
    var menuExpanded by remember { mutableStateOf(false) }
    val cleanTitle = remember(document.displayName) { FileUtils.cleanBookTitle(document.displayName) }
    val progressPct = (document.readingProgress * 100f).toInt().coerceIn(0, 100)

    Surface(
        onClick = onOpen,
        shape = RoundedCornerShape(16.dp),
        color = if (isSelected) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.6f)
        else MaterialTheme.colorScheme.surfaceContainerLowest,
        border = BorderStroke(
            if (isSelected) 1.5.dp else 0.75.dp,
            if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant
        ),
        shadowElevation = 1.dp,
        modifier = modifier.testTag("book_grid_card_${document.id}")
    ) {
        Column(
            modifier = Modifier.padding(10.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Box(modifier = Modifier.fillMaxWidth()) {
                BookCoverView(
                    document = document,
                    modifier = Modifier
                        .fillMaxWidth()
                        .aspectRatio(0.71f)
                )
                if (isMissing) {
                    Surface(
                        color = MaterialTheme.colorScheme.errorContainer,
                        shape = RoundedCornerShape(8.dp),
                        modifier = Modifier
                            .align(Alignment.BottomStart)
                            .padding(6.dp)
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(3.dp)
                        ) {
                            Icon(Icons.Filled.ErrorOutline, null, tint = MaterialTheme.colorScheme.error, modifier = Modifier.size(12.dp))
                            Text("Missing", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onErrorContainer)
                        }
                    }
                }
            }

            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = cleanTitle,
                    fontFamily = LiterarySerifFontFamily,
                    fontWeight = FontWeight.SemiBold,
                    style = MaterialTheme.typography.titleSmall,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                if (document.author.isNotBlank()) {
                    Text(
                        text = document.author,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                LinearProgressIndicator(
                    progress = { document.readingProgress.coerceIn(0f, 1f) },
                    color = AntiqueGold,
                    trackColor = MaterialTheme.colorScheme.surfaceVariant,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(3.5.dp)
                        .clip(CircleShape)
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "$progressPct% · ${document.pageCount}p",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        IconButton(
                            onClick = onToggleFavorite,
                            modifier = Modifier.size(30.dp)
                        ) {
                            Icon(
                                if (document.isFavorite) Icons.Filled.Star else Icons.Outlined.StarBorder,
                                contentDescription = "Toggle favorite",
                                tint = if (document.isFavorite) AntiqueGold else MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(16.dp)
                            )
                        }
                        Box {
                            IconButton(
                                onClick = { menuExpanded = true },
                                modifier = Modifier.size(30.dp)
                            ) {
                                Icon(
                                    Icons.Filled.MoreVert,
                                    contentDescription = "Book actions",
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(16.dp)
                                )
                            }
                            BookOverflowMenu(
                                expanded = menuExpanded,
                                onDismiss = { menuExpanded = false },
                                onRename = { menuExpanded = false; onRename() },
                                onMove = { menuExpanded = false; onMoveToCollection() },
                                onShare = { menuExpanded = false; onShare() },
                                onDelete = { menuExpanded = false; onDelete() }
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun BookListRow(
    document: PdfDocumentEntity,
    isMissing: Boolean,
    onOpen: () -> Unit,
    onToggleFavorite: () -> Unit,
    onRename: () -> Unit,
    onMoveToCollection: () -> Unit,
    onShare: () -> Unit,
    onDelete: () -> Unit,
    modifier: Modifier = Modifier,
    isSelected: Boolean = false
) {
    var menuExpanded by remember { mutableStateOf(false) }
    val cleanTitle = remember(document.displayName) { FileUtils.cleanBookTitle(document.displayName) }
    val progressPct = (document.readingProgress * 100f).toInt().coerceIn(0, 100)

    Surface(
        onClick = onOpen,
        shape = RoundedCornerShape(16.dp),
        color = if (isSelected) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f)
        else MaterialTheme.colorScheme.surfaceContainerLowest,
        border = BorderStroke(
            if (isSelected) 1.5.dp else 0.75.dp,
            if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant
        ),
        modifier = modifier
            .fillMaxWidth()
            .testTag("book_list_row_${document.id}")
    ) {
        Row(
            modifier = Modifier.padding(12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            BookCoverView(
                document = document,
                modifier = Modifier
                    .width(56.dp)
                    .height(78.dp)
            )

            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Text(
                    text = cleanTitle,
                    fontFamily = LiterarySerifFontFamily,
                    fontWeight = FontWeight.SemiBold,
                    style = MaterialTheme.typography.titleMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                if (document.author.isNotBlank()) {
                    Text(
                        text = document.author,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = "${document.pageCount} pages · ${FileUtils.formatFileSize(document.fileSizeBytes)}",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    if (document.lastOpenedAt > 0L) {
                        Text(
                            text = "· ${FileUtils.formatDate(document.lastOpenedAt)}",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                if (isMissing) {
                    Text(
                        text = "File moved or missing — tap to relink",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.error
                    )
                } else {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        LinearProgressIndicator(
                            progress = { document.readingProgress.coerceIn(0f, 1f) },
                            color = AntiqueGold,
                            trackColor = MaterialTheme.colorScheme.surfaceVariant,
                            modifier = Modifier
                                .weight(1f)
                                .height(4.dp)
                                .clip(CircleShape)
                        )
                        Text(
                            text = "$progressPct%",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                }
            }

            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                IconButton(onClick = onToggleFavorite, modifier = Modifier.size(36.dp)) {
                    Icon(
                        if (document.isFavorite) Icons.Filled.Star else Icons.Outlined.StarBorder,
                        contentDescription = "Favorite",
                        tint = if (document.isFavorite) AntiqueGold else MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(20.dp)
                    )
                }
                Box {
                    IconButton(onClick = { menuExpanded = true }, modifier = Modifier.size(36.dp)) {
                        Icon(Icons.Filled.MoreVert, contentDescription = "More actions", modifier = Modifier.size(20.dp))
                    }
                    BookOverflowMenu(
                        expanded = menuExpanded,
                        onDismiss = { menuExpanded = false },
                        onRename = { menuExpanded = false; onRename() },
                        onMove = { menuExpanded = false; onMoveToCollection() },
                        onShare = { menuExpanded = false; onShare() },
                        onDelete = { menuExpanded = false; onDelete() }
                    )
                }
            }
        }
    }
}

@Composable
private fun BookOverflowMenu(
    expanded: Boolean,
    onDismiss: () -> Unit,
    onRename: () -> Unit,
    onMove: () -> Unit,
    onShare: () -> Unit,
    onDelete: () -> Unit
) {
    DropdownMenu(expanded = expanded, onDismissRequest = onDismiss) {
        DropdownMenuItem(text = { Text("Rename Book") }, leadingIcon = { Icon(Icons.Filled.Edit, null) }, onClick = onRename)
        DropdownMenuItem(text = { Text("Move to Collection") }, leadingIcon = { Icon(Icons.Filled.DriveFileMove, null) }, onClick = onMove)
        DropdownMenuItem(text = { Text("Share PDF") }, leadingIcon = { Icon(Icons.Filled.Share, null) }, onClick = onShare)
        DropdownMenuItem(text = { Text("Delete") }, leadingIcon = { Icon(Icons.Filled.Delete, null, tint = MaterialTheme.colorScheme.error) }, onClick = onDelete)
    }
}

@Composable
fun BookFlowEmptyState(
    title: String,
    subtitle: String,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 28.dp, vertical = 32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Image(
            painter = painterResource(id = R.drawable.img_bookflow_empty_shelf_1796883994896),
            contentDescription = title,
            contentScale = ContentScale.Crop,
            modifier = Modifier
                .fillMaxWidth(0.75f)
                .aspectRatio(4f / 3f)
                .clip(RoundedCornerShape(20.dp))
                .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(20.dp))
        )
        Text(
            text = title,
            style = MaterialTheme.typography.headlineSmall,
            textAlign = TextAlign.Center
        )
        Text(
            text = subtitle,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center
        )
        if (actionLabel != null && onAction != null) {
            Button(
                onClick = onAction,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.padding(top = 4.dp)
            ) {
                Text(actionLabel)
            }
        }
    }
}

@Composable
fun RenameBookDialog(
    currentName: String,
    onConfirm: (String) -> Unit,
    onDismiss: () -> Unit
) {
    var name by remember { mutableStateOf(FileUtils.cleanBookTitle(currentName)) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Rename Book") },
        text = {
            OutlinedTextField(
                value = name,
                onValueChange = { name = it },
                singleLine = true,
                label = { Text("Book title") },
                modifier = Modifier.fillMaxWidth()
            )
        },
        confirmButton = {
            Button(onClick = { onConfirm(name); onDismiss() }, enabled = name.isNotBlank()) { Text("Save") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}

@Composable
fun CreateCollectionDialog(
    onCreate: (name: String, colorHex: Long) -> Unit,
    onDismiss: () -> Unit
) {
    var name by remember { mutableStateOf("") }
    var selectedColor by remember { mutableStateOf(CollectionColorPalette.first()) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("New Collection") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    singleLine = true,
                    label = { Text("Collection name") },
                    placeholder = { Text("e.g. Literature, Design, Research") },
                    modifier = Modifier.fillMaxWidth().testTag("input_collection_name")
                )
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    CollectionColorPalette.forEach { hex ->
                        Box(
                            modifier = Modifier
                                .size(28.dp)
                                .clip(CircleShape)
                                .background(Color(hex))
                                .border(
                                    if (selectedColor == hex) 2.5.dp else 0.dp,
                                    MaterialTheme.colorScheme.onSurface,
                                    CircleShape
                                )
                                .clickable { selectedColor = hex }
                        )
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = { onCreate(name, selectedColor); onDismiss() },
                enabled = name.isNotBlank(),
                modifier = Modifier.testTag("btn_confirm_create_collection")
            ) { Text("Create") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}

@Composable
fun MoveToCollectionDialog(
    folders: List<FolderEntity>,
    currentFolderId: Long?,
    onSelectFolder: (Long?) -> Unit,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Move to Collection") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Surface(
                    onClick = { onSelectFolder(null); onDismiss() },
                    shape = RoundedCornerShape(10.dp),
                    color = if (currentFolderId == null) MaterialTheme.colorScheme.primaryContainer else Color.Transparent
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Icon(Icons.Filled.Folder, null, tint = MaterialTheme.colorScheme.primary)
                        Text("All Books (No Collection)", style = MaterialTheme.typography.bodyMedium)
                    }
                }
                folders.forEach { folder ->
                    Surface(
                        onClick = { onSelectFolder(folder.id); onDismiss() },
                        shape = RoundedCornerShape(10.dp),
                        color = if (currentFolderId == folder.id) MaterialTheme.colorScheme.primaryContainer else Color.Transparent
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Icon(Icons.Filled.Folder, null, tint = Color(folder.colorHex))
                            Text(folder.name, style = MaterialTheme.typography.bodyMedium)
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Close") } }
    )
}
