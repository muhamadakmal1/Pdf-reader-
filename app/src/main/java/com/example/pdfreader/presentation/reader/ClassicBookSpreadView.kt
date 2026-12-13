package com.example.pdfreader.presentation.reader

import android.graphics.Bitmap
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.pdfreader.domain.model.PageTurnSpeed
import com.example.pdfreader.domain.model.PdfAnnotationOp
import com.example.pdfreader.domain.model.ReadingDirection
import com.example.pdfreader.domain.model.ReadingTheme
import com.example.pdfreader.domain.model.SearchMatch
import com.example.pdfreader.pdf.renderer.PageDimensions
import com.example.pdfreader.pdf.renderer.PdfSession
import kotlin.math.abs

/**
 * Classic Book Mode — Authentic two-page hardcover spread with center book spine,
 * stacked outer page edges reflecting reading progress, subtle warm paper texture,
 * and real rendered PDF bitmaps on both facing pages.
 */
@Composable
fun ClassicBookSpreadView(
    session: PdfSession,
    currentPage: Int,
    totalPages: Int,
    documentVersion: Int,
    readingTheme: ReadingTheme,
    readingDirection: ReadingDirection,
    turnSpeed: PageTurnSpeed,
    readingMarginsDp: Float,
    zoomScale: Float,
    searchMatches: List<SearchMatch>,
    activeMatchIndex: Int,
    annotations: List<PdfAnnotationOp>,
    onPageChanged: (Int) -> Unit,
    onToggleToolbar: () -> Unit,
    onDoubleTapZoom: () -> Unit,
    modifier: Modifier = Modifier
) {
    val isRtl = readingDirection == ReadingDirection.RTL
    // Pair pages cleanly: (0,1), (2,3), (4,5)...
    val spreadIndex = currentPage / 2
    val firstPage = spreadIndex * 2
    val secondPage = (firstPage + 1).takeIf { it < totalPages }

    val leftPageIdx = if (isRtl) secondPage else firstPage
    val rightPageIdx = if (isRtl) firstPage else secondPage

    val totalSpreads = ((totalPages + 1) / 2).coerceAtLeast(1)
    val leftProgressRatio = ((spreadIndex.toFloat()) / totalSpreads.toFloat()).coerceIn(0.08f, 1f)
    val rightProgressRatio = (1f - leftProgressRatio).coerceIn(0.08f, 1f)

    var dims by remember(firstPage, documentVersion) { mutableStateOf(PageDimensions(595f, 842f)) }
    LaunchedEffect(session, firstPage, documentVersion) {
        dims = session.getPageDimensions(firstPage)
    }

    val singleAspect = (dims.widthPoints / dims.heightPoints.coerceAtLeast(1f)).coerceIn(0.55f, 1.4f)
    val spreadAspect = (singleAspect * 2f).coerceIn(1.1f, 2.2f)
    val pageSurfaceColor = readingThemePageSurfaceColor(readingTheme)
    val boardColor = if (readingTheme.isDark) Color(0xFF2B221B) else Color(0xFF4B3728)
    val pageEdgeColor = if (readingTheme.isDark) Color(0xFF3A332B) else Color(0xFFE7DEC9)

    var dragAccum by remember { mutableFloatStateOf(0f) }

    BoxWithConstraints(
        modifier = modifier
            .fillMaxSize()
            .padding(horizontal = (readingMarginsDp * 0.75f).dp, vertical = (readingMarginsDp * 0.65f).dp)
            .testTag("classic_book_spread_surface")
            .pointerInput(spreadIndex, totalPages, isRtl, zoomScale) {
                detectTapGestures(
                    onTap = { tap ->
                        val w = size.width.toFloat().coerceAtLeast(1f)
                        when {
                            tap.x / w > 0.78f -> {
                                val nextStart = if (isRtl) (spreadIndex - 1) * 2 else (spreadIndex + 1) * 2
                                if (nextStart in 0 until totalPages) onPageChanged(nextStart)
                            }
                            tap.x / w < 0.22f -> {
                                val prevStart = if (isRtl) (spreadIndex + 1) * 2 else (spreadIndex - 1) * 2
                                if (prevStart in 0 until totalPages) onPageChanged(prevStart)
                            }
                            else -> onToggleToolbar()
                        }
                    },
                    onDoubleTap = { onDoubleTapZoom() }
                )
            }
            .pointerInput(spreadIndex, totalPages, isRtl, zoomScale) {
                if (zoomScale > 1.08f) return@pointerInput
                detectHorizontalDragGestures(
                    onDragStart = { dragAccum = 0f },
                    onHorizontalDrag = { change, dragAmount ->
                        change.consume()
                        dragAccum += dragAmount
                    },
                    onDragEnd = {
                        if (abs(dragAccum) > 70f) {
                            val goForward = if (isRtl) dragAccum > 0f else dragAccum < 0f
                            val nextSpread = if (goForward) spreadIndex + 1 else spreadIndex - 1
                            val targetPage = nextSpread * 2
                            if (targetPage in 0 until totalPages) {
                                onPageChanged(targetPage)
                            }
                        }
                        dragAccum = 0f
                    }
                )
            },
        contentAlignment = Alignment.Center
    ) {
        val density = LocalDensity.current
        val maxWpx = with(density) { maxWidth.toPx() }
        val maxHpx = with(density) { maxHeight.toPx() }
        val fitH = maxWpx / spreadAspect
        val bookModifier = if (fitH <= maxHpx) {
            Modifier.fillMaxWidth().aspectRatio(spreadAspect)
        } else {
            Modifier.fillMaxHeight().aspectRatio(spreadAspect, matchHeightConstraintsFirst = true)
        }
        val perPageRenderW = ((maxWpx * 0.52f) * zoomScale.coerceIn(1f, 2f)).toInt().coerceIn(420, 1280)

        AnimatedContent(
            targetState = spreadIndex,
            transitionSpec = {
                val forward = targetState > initialState
                val dir = if (isRtl) !forward else forward
                (slideInHorizontally(tween(turnSpeed.durationMs)) { full -> if (dir) full / 4 else -full / 4 } +
                    fadeIn(tween(turnSpeed.durationMs))) togetherWith
                    (slideOutHorizontally(tween(turnSpeed.durationMs)) { full -> if (dir) -full / 4 else full / 4 } +
                        fadeOut(tween(turnSpeed.durationMs / 2)))
            },
            label = "classic_book_spread_turn"
        ) { animatedSpread ->
            val spFirst = animatedSpread * 2
            val spSecond = (spFirst + 1).takeIf { it < totalPages }
            val spLeft = if (isRtl) spSecond else spFirst
            val spRight = if (isRtl) spFirst else spSecond

            // Hardcover outer boards + stacked paper edges + two facing real PDF pages
            Surface(
                modifier = bookModifier
                    .shadow(14.dp, RoundedCornerShape(8.dp)),
                color = boardColor,
                shape = RoundedCornerShape(8.dp)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(horizontal = 6.dp, vertical = 5.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    // Left stacked page edges (thickness reflects pages read so far)
                    BookStackedEdge(
                        thicknessFraction = leftProgressRatio,
                        baseColor = pageEdgeColor,
                        isDark = readingTheme.isDark,
                        modifier = Modifier.fillMaxHeight().width((4f + 5f * leftProgressRatio).dp)
                    )

                    // Open two-page facing spread
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight()
                            .clip(RoundedCornerShape(3.dp))
                            .background(pageSurfaceColor)
                            .border(0.5.dp, Color.Black.copy(alpha = 0.14f), RoundedCornerShape(3.dp))
                    ) {
                        Row(modifier = Modifier.fillMaxSize()) {
                            // Left Facing Page
                            Box(modifier = Modifier.weight(1f).fillMaxHeight()) {
                                if (spLeft != null) {
                                    SpreadSingleLeaf(
                                        session = session,
                                        pageIndex = spLeft,
                                        documentVersion = documentVersion,
                                        renderWidthPx = perPageRenderW,
                                        readingTheme = readingTheme,
                                        searchMatches = searchMatches,
                                        activeMatchIndex = activeMatchIndex,
                                        annotations = annotations,
                                        isLeftLeaf = true
                                    )
                                } else {
                                    EmptyEndpaperLeaf(readingTheme)
                                }
                            }

                            // Right Facing Page
                            Box(modifier = Modifier.weight(1f).fillMaxHeight()) {
                                if (spRight != null) {
                                    SpreadSingleLeaf(
                                        session = session,
                                        pageIndex = spRight,
                                        documentVersion = documentVersion,
                                        renderWidthPx = perPageRenderW,
                                        readingTheme = readingTheme,
                                        searchMatches = searchMatches,
                                        activeMatchIndex = activeMatchIndex,
                                        annotations = annotations,
                                        isLeftLeaf = false
                                    )
                                } else {
                                    EmptyEndpaperLeaf(readingTheme)
                                }
                            }
                        }

                        // Subtle procedural warm paper grain texture overlay
                        PaperGrainOverlay(isDark = readingTheme.isDark, modifier = Modifier.fillMaxSize())

                        // Authentic Center Book Spine Gutter Shadow
                        Box(
                            modifier = Modifier
                                .align(Alignment.Center)
                                .fillMaxHeight()
                                .width(28.dp)
                                .background(
                                    Brush.horizontalGradient(
                                        colors = listOf(
                                            Color.Transparent,
                                            Color.Black.copy(alpha = if (readingTheme.isDark) 0.36f else 0.14f),
                                            Color.Black.copy(alpha = if (readingTheme.isDark) 0.58f else 0.28f),
                                            Color.Black.copy(alpha = if (readingTheme.isDark) 0.36f else 0.14f),
                                            Color.Transparent
                                        )
                                    )
                                )
                        )
                    }

                    // Right stacked page edges (thickness reflects pages remaining)
                    BookStackedEdge(
                        thicknessFraction = rightProgressRatio,
                        baseColor = pageEdgeColor,
                        isDark = readingTheme.isDark,
                        modifier = Modifier.fillMaxHeight().width((4f + 5f * rightProgressRatio).dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun SpreadSingleLeaf(
    session: PdfSession,
    pageIndex: Int,
    documentVersion: Int,
    renderWidthPx: Int,
    readingTheme: ReadingTheme,
    searchMatches: List<SearchMatch>,
    activeMatchIndex: Int,
    annotations: List<PdfAnnotationOp>,
    isLeftLeaf: Boolean
) {
    var bitmap by remember(pageIndex, documentVersion, renderWidthPx) {
        mutableStateOf<Bitmap?>(session.getCachedBitmap(pageIndex, renderWidthPx))
    }
    LaunchedEffect(session, pageIndex, documentVersion, renderWidthPx) {
        session.renderPage(pageIndex, renderWidthPx).onSuccess { bmp -> bitmap = bmp }
    }

    val themeFilter = remember(readingTheme) { readingThemeColorFilter(readingTheme) }
    val pageMatches = remember(searchMatches, pageIndex) { searchMatches.filter { it.pageIndex == pageIndex } }
    val pageAnns = remember(annotations, pageIndex) { annotations.filter { it.pageIndex == pageIndex || it.applyToAllPages } }

    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        val bmp = bitmap
        if (bmp != null && !bmp.isRecycled) {
            Image(
                bitmap = bmp.asImageBitmap(),
                contentDescription = "Book page ${pageIndex + 1}",
                contentScale = ContentScale.FillBounds,
                colorFilter = themeFilter,
                modifier = Modifier.fillMaxSize()
            )
            Canvas(modifier = Modifier.fillMaxSize()) {
                for (match in pageMatches) {
                    val box = match.boundingBox ?: continue
                    val isCurrent = match.matchIndexInDoc == activeMatchIndex
                    drawRect(
                        color = if (isCurrent) Color(0x99D97706) else Color(0x66FBBF24),
                        topLeft = Offset(box.left * size.width, box.top * size.height),
                        size = Size(
                            ((box.right - box.left) * size.width).coerceAtLeast(12f),
                            ((box.bottom - box.top) * size.height).coerceAtLeast(10f)
                        )
                    )
                }
                for (op in pageAnns) {
                    drawAnnotationOp(op)
                }
            }
        } else {
            CircularProgressIndicator(modifier = Modifier.size(22.dp), strokeWidth = 2.dp)
        }

        // Subtle folio number at outer bottom corner
        Text(
            text = "${pageIndex + 1}",
            style = MaterialTheme.typography.labelSmall,
            color = if (readingTheme.isDark) Color(0xFFB3A695) else Color(0xFF7D6F61),
            modifier = Modifier
                .align(if (isLeftLeaf) Alignment.BottomStart else Alignment.BottomEnd)
                .padding(horizontal = 8.dp, vertical = 4.dp)
        )
    }
}

@Composable
private fun EmptyEndpaperLeaf(readingTheme: ReadingTheme) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(
                if (readingTheme.isDark) Color(0xFF1A1613) else Color(0xFFF3ECE0)
            )
    )
}

@Composable
private fun BookStackedEdge(
    thicknessFraction: Float,
    baseColor: Color,
    isDark: Boolean,
    modifier: Modifier = Modifier
) {
    Canvas(modifier = modifier) {
        drawRect(color = baseColor)
        val lines = (3 + (thicknessFraction * 5).toInt()).coerceIn(3, 8)
        val step = size.width / lines
        val lineColor = if (isDark) Color.Black.copy(alpha = 0.45f) else Color(0xFF8C7A64).copy(alpha = 0.35f)
        for (i in 1 until lines) {
            val x = i * step
            drawLine(lineColor, Offset(x, 0f), Offset(x, size.height), strokeWidth = 0.8f)
        }
    }
}

@Composable
private fun PaperGrainOverlay(isDark: Boolean, modifier: Modifier = Modifier) {
    Canvas(modifier = modifier) {
        val grainColor = if (isDark) Color.White.copy(alpha = 0.018f) else Color(0xFF7A5C3E).copy(alpha = 0.025f)
        // Deterministic lightweight fiber pattern — zero allocations
        val stepX = (size.width / 18f).coerceAtLeast(24f)
        val stepY = (size.height / 24f).coerceAtLeast(24f)
        var row = 0
        var y = stepY * 0.5f
        while (y < size.height) {
            var col = 0
            var x = (if (row % 2 == 0) 0f else stepX * 0.45f)
            while (x < size.width) {
                val hash = ((row * 73 + col * 37) % 11)
                val len = 3f + hash * 0.6f
                drawLine(
                    color = grainColor,
                    start = Offset(x, y),
                    end = Offset(x + len, y + (hash % 3 - 1) * 0.8f),
                    strokeWidth = 0.75f
                )
                x += stepX
                col++
            }
            y += stepY
            row++
        }
    }
}
