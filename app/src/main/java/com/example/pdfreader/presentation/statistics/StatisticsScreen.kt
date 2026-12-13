package com.example.pdfreader.presentation.statistics

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.MenuBook
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.EditNote
import androidx.compose.material.icons.filled.LocalFireDepartment
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.TrendingUp
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.pdfreader.data.database.entity.PdfDocumentEntity
import com.example.pdfreader.domain.model.DailyReadingStat
import com.example.pdfreader.presentation.common.BookCoverView
import com.example.pdfreader.presentation.home.LibraryUiState
import com.example.pdfreader.utils.FileUtils
import com.example.ui.theme.AntiqueGold
import com.example.ui.theme.EditorialSerifFontFamily
import com.example.ui.theme.LiterarySerifFontFamily
import com.example.ui.theme.ForestComplete

/**
 * BookFlow Reading Analytics Dashboard.
 * Displays locally tracked foreground reading metrics: total books, completed, currently reading,
 * total reading time, pages read today, 7-day weekly reading activity chart, reading streak,
 * per-book reading progress, and recent bookmarks & notes.
 */
@Composable
fun StatisticsScreen(
    uiState: LibraryUiState,
    onOpenDocument: (Long) -> Unit
) {
    val analytics = uiState.analytics
    val docsById = remember(uiState.allDocuments) { uiState.allDocuments.associateBy { it.id } }
    val booksByProgress = remember(uiState.allDocuments) {
        uiState.allDocuments.sortedByDescending { it.lastOpenedAt.coerceAtLeast(if (it.readingProgress > 0f) 1L else 0L) }
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .testTag("statistics_screen_list"),
        contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 16.dp, bottom = 110.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        // Title Header
        item {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    text = "Reading Insights",
                    fontFamily = EditorialSerifFontFamily,
                    fontWeight = FontWeight.Bold,
                    style = MaterialTheme.typography.headlineMedium
                )
                Text(
                    text = "Tracked locally during active foreground reading sessions",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        // Streak & Today Banner
        item {
            Surface(
                shape = RoundedCornerShape(22.dp),
                color = MaterialTheme.colorScheme.surfaceContainerLowest,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                shadowElevation = 2.dp,
                modifier = Modifier.fillMaxWidth().testTag("card_reading_streak_today")
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(
                            Brush.horizontalGradient(
                                colors = listOf(
                                    MaterialTheme.colorScheme.primary.copy(alpha = 0.12f),
                                    AntiqueGold.copy(alpha = 0.08f)
                                )
                            )
                        )
                        .padding(18.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Icon(
                                    Icons.Filled.LocalFireDepartment,
                                    contentDescription = "Reading streak",
                                    tint = AntiqueGold,
                                    modifier = Modifier.size(20.dp)
                                )
                                Text(
                                    text = "${analytics.currentStreakDays} Day Streak",
                                    fontFamily = EditorialSerifFontFamily,
                                    fontWeight = FontWeight.Bold,
                                    style = MaterialTheme.typography.headlineSmall
                                )
                            }
                            Text(
                                text = if (analytics.currentStreakDays > 0) {
                                    "Keep your daily reading rhythm alive"
                                } else {
                                    "Open any book today to begin a reading streak"
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = MaterialTheme.colorScheme.surfaceContainerLowest,
                            border = BorderStroke(0.75.dp, MaterialTheme.colorScheme.outlineVariant)
                        ) {
                            Column(
                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                                horizontalAlignment = Alignment.CenterHorizontally
                            ) {
                                Text(
                                    text = "${analytics.pagesReadToday}",
                                    style = MaterialTheme.typography.titleLarge,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.primary
                                )
                                Text(
                                    text = "Pages Today",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }
            }
        }

        // 2x2 Key Metrics Grid
        item {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    MetricTile(
                        label = "Total Books",
                        value = analytics.totalBooks.toString(),
                        icon = Icons.AutoMirrored.Filled.MenuBook,
                        accent = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.weight(1f)
                    )
                    MetricTile(
                        label = "Completed",
                        value = analytics.booksCompleted.toString(),
                        icon = Icons.Filled.CheckCircle,
                        accent = ForestComplete,
                        modifier = Modifier.weight(1f)
                    )
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    MetricTile(
                        label = "Currently Reading",
                        value = analytics.currentlyReading.toString(),
                        icon = Icons.Filled.TrendingUp,
                        accent = AntiqueGold,
                        modifier = Modifier.weight(1f)
                    )
                    MetricTile(
                        label = "Reading Time",
                        value = FileUtils.formatReadingDuration(analytics.totalReadingSeconds),
                        icon = Icons.Filled.Schedule,
                        accent = MaterialTheme.colorScheme.tertiary,
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }

        // Weekly Reading Activity Chart
        item {
            WeeklyReadingActivityCard(weeklyStats = analytics.weeklyActivity)
        }

        // Per-Book Reading Progress
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Progress by Book",
                    fontFamily = EditorialSerifFontFamily,
                    fontWeight = FontWeight.Bold,
                    style = MaterialTheme.typography.titleLarge
                )
                Text(
                    text = "${uiState.allBookmarks.size} bookmarks · ${uiState.allNotes.size} notes",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        if (booksByProgress.isEmpty()) {
            item {
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerLowest,
                    border = BorderStroke(0.75.dp, MaterialTheme.colorScheme.outlineVariant),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = "Import books and start reading to see per-book reading progress and time spent.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(18.dp)
                    )
                }
            }
        } else {
            items(booksByProgress, key = { it.id }) { doc ->
                BookProgressRow(
                    document = doc,
                    onClick = { onOpenDocument(doc.id) }
                )
            }
        }

        // Recent Notes & Bookmarks Summary
        if (uiState.allNotes.isNotEmpty() || uiState.allBookmarks.isNotEmpty()) {
            item {
                Text(
                    text = "Recent Bookmarks & Notes",
                    fontFamily = EditorialSerifFontFamily,
                    fontWeight = FontWeight.Bold,
                    style = MaterialTheme.typography.titleLarge,
                    modifier = Modifier.padding(top = 4.dp)
                )
            }

            items(uiState.allNotes.take(4), key = { "note_${it.id}" }) { note ->
                val book = docsById[note.documentId]
                Surface(
                    onClick = { if (book != null) onOpenDocument(book.id) },
                    shape = RoundedCornerShape(14.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerLowest,
                    border = BorderStroke(0.75.dp, MaterialTheme.colorScheme.outlineVariant),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(14.dp),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        verticalAlignment = Alignment.Top
                    ) {
                        Box(
                            modifier = Modifier
                                .size(34.dp)
                                .clip(CircleShape)
                                .background(Color(note.colorArgb).copy(alpha = 0.2f)),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                Icons.Filled.EditNote,
                                contentDescription = "Personal note",
                                tint = Color(note.colorArgb),
                                modifier = Modifier.size(18.dp)
                            )
                        }
                        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(
                                text = "${book?.let { FileUtils.cleanBookTitle(it.displayName) } ?: "Book"} · Page ${note.pageIndex + 1}",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.primary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = note.content,
                                style = MaterialTheme.typography.bodyMedium,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }

            items(uiState.allBookmarks.take(4), key = { "bm_${it.id}" }) { bm ->
                val book = docsById[bm.documentId]
                Surface(
                    onClick = { if (book != null) onOpenDocument(book.id) },
                    shape = RoundedCornerShape(14.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerLowest,
                    border = BorderStroke(0.75.dp, MaterialTheme.colorScheme.outlineVariant),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(14.dp),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            Icons.Filled.Bookmark,
                            contentDescription = "Bookmark",
                            tint = AntiqueGold,
                            modifier = Modifier.size(20.dp)
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = bm.label,
                                style = MaterialTheme.typography.titleSmall,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = "${book?.let { FileUtils.cleanBookTitle(it.displayName) } ?: "Book"} · Page ${bm.pageIndex + 1}",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun MetricTile(
    label: String,
    value: String,
    icon: ImageVector,
    accent: Color,
    modifier: Modifier = Modifier
) {
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLowest,
        border = BorderStroke(0.75.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = modifier
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(34.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(accent.copy(alpha = 0.14f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(icon, contentDescription = null, tint = accent, modifier = Modifier.size(18.dp))
            }
            Text(
                text = value,
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.Bold
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
private fun WeeklyReadingActivityCard(
    weeklyStats: List<DailyReadingStat>
) {
    val stats = if (weeklyStats.isNotEmpty()) weeklyStats else FileUtils.last7DayKeysWithLabels().map { (k, l) ->
        DailyReadingStat(k, l, 0L, 0)
    }
    val maxPages = remember(stats) { (stats.maxOfOrNull { it.pagesRead } ?: 0).coerceAtLeast(1) }
    val maxMinutes = remember(stats) { (stats.maxOfOrNull { (it.durationSeconds / 60L).toInt() } ?: 0).coerceAtLeast(1) }
    val usePagesMetric = remember(stats) { stats.sumOf { it.pagesRead } > 0 }
    val weeklyTotalPages = remember(stats) { stats.sumOf { it.pagesRead } }
    val weeklyTotalSeconds = remember(stats) { stats.sumOf { it.durationSeconds } }

    val primaryColor = MaterialTheme.colorScheme.primary
    val trackColor = MaterialTheme.colorScheme.surfaceVariant
    val gridColor = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)

    Surface(
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLowest,
        border = BorderStroke(0.75.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier.fillMaxWidth().testTag("card_weekly_activity_chart")
    ) {
        Column(
            modifier = Modifier.padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column {
                    Text(
                        text = "Weekly Reading Activity",
                        fontFamily = EditorialSerifFontFamily,
                        fontWeight = FontWeight.Bold,
                        style = MaterialTheme.typography.titleMedium
                    )
                    Text(
                        text = "$weeklyTotalPages pages · ${FileUtils.formatReadingDuration(weeklyTotalSeconds)} past 7 days",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            // Custom Compose Canvas Bar Chart
            Canvas(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(136.dp)
                    .padding(top = 8.dp)
            ) {
                val count = stats.size.coerceAtLeast(1)
                val slotWidth = size.width / count
                val barWidth = (slotWidth * 0.46f).coerceIn(14f, 44f)
                val chartHeight = size.height

                // Subtle horizontal baseline guides
                for (i in 0..2) {
                    val y = chartHeight * (i / 2f)
                    drawLine(
                        color = gridColor,
                        start = Offset(0f, y),
                        end = Offset(size.width, y),
                        strokeWidth = 1f
                    )
                }

                stats.forEachIndexed { idx, day ->
                    val ratio = if (usePagesMetric) {
                        day.pagesRead.toFloat() / maxPages.toFloat()
                    } else {
                        (day.durationSeconds / 60f) / maxMinutes.toFloat()
                    }.coerceIn(0f, 1f)

                    val left = idx * slotWidth + (slotWidth - barWidth) / 2f
                    val radius = CornerRadius(barWidth * 0.35f, barWidth * 0.35f)

                    // Background pill track
                    drawRoundRect(
                        color = trackColor,
                        topLeft = Offset(left, 0f),
                        size = Size(barWidth, chartHeight),
                        cornerRadius = radius
                    )

                    if (ratio > 0f) {
                        val barH = (chartHeight * ratio).coerceAtLeast(10f)
                        val barBrush = Brush.verticalGradient(
                            colors = listOf(AntiqueGold, primaryColor),
                            startY = chartHeight - barH,
                            endY = chartHeight
                        )
                        drawRoundRect(
                            brush = barBrush,
                            topLeft = Offset(left, chartHeight - barH),
                            size = Size(barWidth, barH),
                            cornerRadius = radius
                        )
                    }
                }
            }

            // Day labels + values row
            Row(modifier = Modifier.fillMaxWidth()) {
                stats.forEachIndexed { idx, day ->
                    val isToday = idx == stats.lastIndex
                    Column(
                        modifier = Modifier.weight(1f),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Text(
                            text = day.dayLabel,
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = if (isToday) FontWeight.Bold else FontWeight.Normal,
                            color = if (isToday) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Text(
                            text = if (day.pagesRead > 0) "${day.pagesRead}p" else "—",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun BookProgressRow(
    document: PdfDocumentEntity,
    onClick: () -> Unit
) {
    val cleanTitle = remember(document.displayName) { FileUtils.cleanBookTitle(document.displayName) }
    val progressPct = (document.readingProgress * 100f).toInt().coerceIn(0, 100)

    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLowest,
        border = BorderStroke(0.75.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier.padding(12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            BookCoverView(
                document = document,
                modifier = Modifier.width(46.dp).height(64.dp)
            )
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    text = cleanTitle,
                    fontFamily = LiterarySerifFontFamily,
                    fontWeight = FontWeight.SemiBold,
                    style = MaterialTheme.typography.titleSmall,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = buildString {
                        if (document.author.isNotBlank()) append("${document.author} · ")
                        append("Page ${(document.lastPageRead + 1).coerceAtMost(document.pageCount.coerceAtLeast(1))}/${document.pageCount}")
                        if (document.totalReadingSeconds > 0L) {
                            append(" · ${FileUtils.formatReadingDuration(document.totalReadingSeconds)}")
                        }
                    },
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    LinearProgressIndicator(
                        progress = { document.readingProgress.coerceIn(0f, 1f) },
                        color = if (progressPct >= 98) ForestComplete else AntiqueGold,
                        trackColor = MaterialTheme.colorScheme.surfaceVariant,
                        modifier = Modifier.weight(1f).height(5.dp).clip(CircleShape)
                    )
                    Text(
                        text = "$progressPct%",
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
            }
        }
    }
}
