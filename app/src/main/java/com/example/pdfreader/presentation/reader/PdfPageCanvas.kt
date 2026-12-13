package com.example.pdfreader.presentation.reader

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ColorMatrixColorFilter
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.BrokenImage
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.pdfreader.domain.model.EditableTextBlock
import com.example.pdfreader.domain.model.EditorToolType
import com.example.pdfreader.domain.model.NormalizedPoint
import com.example.pdfreader.domain.model.PageEditabilityInfo
import com.example.pdfreader.domain.model.PdfAnnotationOp
import com.example.pdfreader.domain.model.PdfFontFamilyChoice
import com.example.pdfreader.domain.model.PdfTextAlignment
import com.example.pdfreader.domain.model.PdfTextEditOp
import com.example.pdfreader.domain.model.PdfTextStyleChoice
import com.example.pdfreader.domain.model.ReadingTheme
import com.example.pdfreader.domain.model.SearchMatch
import com.example.pdfreader.pdf.renderer.PageDimensions
import com.example.pdfreader.pdf.renderer.PdfSession
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.util.UUID
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin

@Composable
fun PdfPageView(
    session: PdfSession,
    pageIndex: Int,
    documentVersion: Int,
    renderWidthPx: Int,
    readingTheme: ReadingTheme,
    searchMatches: List<SearchMatch>,
    activeMatchIndex: Int,
    annotations: List<PdfAnnotationOp>,
    isEditMode: Boolean,
    activeTool: EditorToolType,
    activeColorArgb: Long,
    strokeWidth: Float,
    onAddAnnotation: (PdfAnnotationOp) -> Unit,
    onEraseAt: (Int, Float, Float) -> Unit,
    onRequestTextInputAt: (Int, Float, Float, EditorToolType) -> Unit,
    onToggleFullScreen: () -> Unit,
    onDoubleTapZoom: () -> Unit,
    modifier: Modifier = Modifier,
    showPageBadge: Boolean = true,
    isTextEditMode: Boolean = false,
    pageEditability: PageEditabilityInfo? = null,
    selectedTextBlockId: String? = null,
    pendingTextEdits: List<PdfTextEditOp> = emptyList(),
    showLiveTextPreview: Boolean = true,
    onSelectTextBlock: (EditableTextBlock?) -> Unit = {}
) {
    var dimensions by remember(pageIndex, documentVersion) { mutableStateOf(PageDimensions(595f, 842f)) }
    var bitmap by remember(pageIndex, documentVersion, renderWidthPx) {
        mutableStateOf(session.getCachedBitmap(pageIndex, renderWidthPx))
    }
    var renderFailed by remember(pageIndex, documentVersion) { mutableStateOf(false) }
    var retryTick by remember { mutableIntStateOf(0) }
    var canvasSize by remember { mutableStateOf(IntSize(1, 1)) }

    var annotationBitmaps by remember { mutableStateOf<Map<String, Bitmap>>(emptyMap()) }

    val livePoints = remember { mutableStateListOf<NormalizedPoint>() }
    var dragStart by remember { mutableStateOf<NormalizedPoint?>(null) }
    var dragCurrent by remember { mutableStateOf<NormalizedPoint?>(null) }

    LaunchedEffect(session, pageIndex, documentVersion, renderWidthPx, retryTick) {
        renderFailed = false
        dimensions = session.getPageDimensions(pageIndex)
        session.renderPage(pageIndex, renderWidthPx)
            .onSuccess { bmp -> bitmap = bmp }
            .onFailure { renderFailed = true }
    }

    val aspectRatio = (dimensions.widthPoints / dimensions.heightPoints.coerceAtLeast(1f)).coerceIn(0.45f, 2.2f)
    val themeColorFilter = remember(readingTheme) { readingThemeColorFilter(readingTheme) }
    val pageMatches = remember(searchMatches, pageIndex) { searchMatches.filter { it.pageIndex == pageIndex } }
    val pageAnnotations = remember(annotations, pageIndex) {
        annotations.filter { it.pageIndex == pageIndex || it.applyToAllPages }
    }
    val pageTextEdits = remember(pendingTextEdits, pageIndex) {
        pendingTextEdits.filter { it.pageIndex == pageIndex }
    }
    val textEditsByBlockId = remember(pageTextEdits) {
        pageTextEdits.associateBy { it.blockId }
    }

    LaunchedEffect(pageAnnotations) {
        val neededPaths = pageAnnotations
            .filter { it.toolType == EditorToolType.IMAGE && !it.imagePath.isNullOrBlank() }
            .mapNotNull { it.imagePath }
            .distinct()
        if (neededPaths.isEmpty()) {
            annotationBitmaps = emptyMap()
            return@LaunchedEffect
        }
        val decoded = withContext(Dispatchers.IO) {
            buildMap<String, Bitmap> {
                for (path in neededPaths) {
                    val existing = annotationBitmaps[path]?.takeIf { !it.isRecycled }
                    if (existing != null) {
                        put(path, existing)
                    } else {
                        decodeDownsampledBitmap(File(path), maxDim = 1024)?.let { bmp ->
                            put(path, bmp)
                        }
                    }
                }
            }
        }
        annotationBitmaps = decoded
    }

    val pageSurfaceBg = readingThemePageSurfaceColor(readingTheme)
    val density = LocalDensity.current

    Surface(
        modifier = modifier
            .fillMaxWidth()
            .aspectRatio(aspectRatio)
            .clip(RoundedCornerShape(4.dp))
            .border(0.5.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f), RoundedCornerShape(4.dp)),
        color = pageSurfaceBg,
        shadowElevation = 4.dp
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .onSizeChanged { canvasSize = it }
                .pointerInput(isEditMode, isTextEditMode, activeTool, pageIndex, pageEditability) {
                    if (isTextEditMode) {
                        detectTapGestures { offset ->
                            val nx = (offset.x / size.width.coerceAtLeast(1)).coerceIn(0f, 1f)
                            val ny = (offset.y / size.height.coerceAtLeast(1)).coerceIn(0f, 1f)
                            val blocks = pageEditability?.blocks.orEmpty()
                            val hit = blocks.minByOrNull { blk ->
                                val b = blk.normalizedBox
                                val inside = nx in (b.left - 0.015f)..(b.right + 0.015f) &&
                                    ny in (b.top - 0.015f)..(b.bottom + 0.015f)
                                if (inside) {
                                    val cx = (b.left + b.right) / 2f
                                    val cy = (b.top + b.bottom) / 2f
                                    kotlin.math.hypot(nx - cx, ny - cy)
                                } else {
                                    Float.MAX_VALUE
                                }
                            }?.takeIf { blk ->
                                val b = blk.normalizedBox
                                nx in (b.left - 0.015f)..(b.right + 0.015f) &&
                                    ny in (b.top - 0.015f)..(b.bottom + 0.015f)
                            }
                            onSelectTextBlock(hit)
                        }
                    } else if (!isEditMode) {
                        detectTapGestures(
                            onTap = { onToggleFullScreen() },
                            onDoubleTap = { onDoubleTapZoom() }
                        )
                    } else if (activeTool == EditorToolType.TEXT_BOX || activeTool == EditorToolType.STICKY_NOTE) {
                        detectTapGestures { offset ->
                            val nx = (offset.x / size.width.coerceAtLeast(1)).coerceIn(0f, 1f)
                            val ny = (offset.y / size.height.coerceAtLeast(1)).coerceIn(0f, 1f)
                            onRequestTextInputAt(pageIndex, nx, ny, activeTool)
                        }
                    } else if (activeTool == EditorToolType.ERASER) {
                        detectTapGestures { offset ->
                            val nx = (offset.x / size.width.coerceAtLeast(1)).coerceIn(0f, 1f)
                            val ny = (offset.y / size.height.coerceAtLeast(1)).coerceIn(0f, 1f)
                            onEraseAt(pageIndex, nx, ny)
                        }
                    }
                }
                .pointerInput(isEditMode, isTextEditMode, activeTool, activeColorArgb, strokeWidth, pageIndex) {
                    if (isEditMode && !isTextEditMode && isDragTool(activeTool)) {
                        detectDragGestures(
                            onDragStart = { start ->
                                val pt = NormalizedPoint(
                                    (start.x / size.width.coerceAtLeast(1)).coerceIn(0f, 1f),
                                    (start.y / size.height.coerceAtLeast(1)).coerceIn(0f, 1f)
                                )
                                livePoints.clear()
                                livePoints.add(pt)
                                dragStart = pt
                                dragCurrent = pt
                                if (activeTool == EditorToolType.ERASER) {
                                    onEraseAt(pageIndex, pt.x, pt.y)
                                }
                            },
                            onDrag = { change, _ ->
                                change.consume()
                                val pt = NormalizedPoint(
                                    (change.position.x / size.width.coerceAtLeast(1)).coerceIn(0f, 1f),
                                    (change.position.y / size.height.coerceAtLeast(1)).coerceIn(0f, 1f)
                                )
                                if (activeTool == EditorToolType.ERASER) {
                                    onEraseAt(pageIndex, pt.x, pt.y)
                                } else {
                                    livePoints.add(pt)
                                    dragCurrent = pt
                                }
                            },
                            onDragEnd = {
                                val start = dragStart
                                val end = dragCurrent
                                if (activeTool != EditorToolType.ERASER && start != null && end != null) {
                                    val op = PdfAnnotationOp(
                                        id = UUID.randomUUID().toString(),
                                        pageIndex = pageIndex,
                                        toolType = activeTool,
                                        colorArgb = activeColorArgb,
                                        strokeWidth = strokeWidth,
                                        alpha = if (activeTool == EditorToolType.HIGHLIGHT) 0.35f else if (activeTool == EditorToolType.PENCIL) 0.65f else 1f,
                                        points = if (activeTool in listOf(
                                                EditorToolType.PEN,
                                                EditorToolType.PENCIL,
                                                EditorToolType.HIGHLIGHT,
                                                EditorToolType.UNDERLINE,
                                                EditorToolType.STRIKETHROUGH
                                            )
                                        ) livePoints.toList() else emptyList(),
                                        startX = start.x,
                                        startY = start.y,
                                        endX = end.x,
                                        endY = end.y
                                    )
                                    onAddAnnotation(op)
                                }
                                livePoints.clear()
                                dragStart = null
                                dragCurrent = null
                            },
                            onDragCancel = {
                                livePoints.clear()
                                dragStart = null
                                dragCurrent = null
                            }
                        )
                    }
                },
            contentAlignment = Alignment.Center
        ) {
            val bmp = bitmap
            if (bmp != null && !bmp.isRecycled) {
                Image(
                    bitmap = bmp.asImageBitmap(),
                    contentDescription = "PDF page ${pageIndex + 1}",
                    contentScale = ContentScale.FillBounds,
                    colorFilter = themeColorFilter,
                    modifier = Modifier.fillMaxSize()
                )
            } else if (renderFailed) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Icon(Icons.Filled.BrokenImage, null, tint = MaterialTheme.colorScheme.error, modifier = Modifier.size(36.dp))
                    Text("Failed rendering page ${pageIndex + 1}", style = MaterialTheme.typography.bodyMedium)
                    OutlinedButton(onClick = { retryTick++ }, modifier = Modifier.padding(top = 8.dp)) {
                        Icon(Icons.Filled.Refresh, null, modifier = Modifier.size(16.dp))
                        Text(" Retry")
                    }
                }
            } else {
                CircularProgressIndicator(modifier = Modifier.size(28.dp), strokeWidth = 2.5.dp)
            }

            // Overlay Canvas for search highlights, selectable text block outlines, and persisted annotations
            Canvas(modifier = Modifier.fillMaxSize()) {
                for (match in pageMatches) {
                    val box = match.boundingBox ?: continue
                    val isCurrent = match.matchIndexInDoc == activeMatchIndex
                    drawRect(
                        color = if (isCurrent) Color(0x99D97706) else Color(0x66FBBF24),
                        topLeft = Offset(box.left * size.width, box.top * size.height),
                        size = Size(
                            ((box.right - box.left) * size.width).coerceAtLeast(18f),
                            ((box.bottom - box.top) * size.height).coerceAtLeast(12f)
                        )
                    )
                }

                if (isTextEditMode && pageEditability != null) {
                    for (blk in pageEditability.blocks) {
                        val b = blk.normalizedBox
                        val isSel = blk.id == selectedTextBlockId
                        val edit = textEditsByBlockId[blk.id]
                        val topLeft = Offset((b.left * size.width - 2f).coerceAtLeast(0f), (b.top * size.height - 2f).coerceAtLeast(0f))
                        val rectSize = Size(
                            ((b.right - b.left) * size.width + 4f).coerceAtLeast(16f),
                            ((b.bottom - b.top) * size.height + 4f).coerceAtLeast(12f)
                        )

                        if (showLiveTextPreview && edit != null) {
                            drawRect(
                                color = pageSurfaceBg.copy(alpha = 0.96f),
                                topLeft = topLeft,
                                size = rectSize
                            )
                        }

                        val borderColor = when {
                            isSel -> Color(0xFF7A4B2A)
                            edit?.isDeletion == true -> Color(0xFFB33A3A)
                            edit != null -> Color(0xFF3F7D58)
                            blk.isFromOcr -> Color(0xFFC59A4B).copy(alpha = 0.7f)
                            else -> Color(0xFF7A4B2A).copy(alpha = 0.45f)
                        }
                        if (isSel) {
                            drawRect(
                                color = Color(0x227A4B2A),
                                topLeft = topLeft,
                                size = rectSize
                            )
                        }
                        drawRect(
                            color = borderColor,
                            topLeft = topLeft,
                            size = rectSize,
                            style = Stroke(
                                width = if (isSel) 3.2f else 1.5f,
                                pathEffect = if (isSel) null else PathEffect.dashPathEffect(floatArrayOf(8f, 5f), 0f)
                            )
                        )
                    }
                }

                for (op in pageAnnotations) {
                    drawAnnotationOp(op, annotationBitmaps)
                }

                val s = dragStart
                val e = dragCurrent
                if (isEditMode && !isTextEditMode && activeTool != EditorToolType.ERASER && s != null && e != null) {
                    val previewOp = PdfAnnotationOp(
                        id = "live",
                        pageIndex = pageIndex,
                        toolType = activeTool,
                        colorArgb = activeColorArgb,
                        strokeWidth = strokeWidth,
                        alpha = if (activeTool == EditorToolType.HIGHLIGHT) 0.35f else 1f,
                        points = livePoints.toList(),
                        startX = s.x,
                        startY = s.y,
                        endX = e.x,
                        endY = e.y
                    )
                    drawAnnotationOp(previewOp, annotationBitmaps)
                }
            }

            if (showLiveTextPreview && pageTextEdits.isNotEmpty() && canvasSize.width > 1) {
                val scalePtToPx = canvasSize.width.toFloat() / dimensions.widthPoints.coerceAtLeast(1f)
                pageTextEdits.forEach { edit ->
                    val b = edit.normalizedBox
                    val xDp = ((b.left * canvasSize.width) / density.density).dp.coerceAtLeast(0.dp)
                    val yDp = ((b.top * canvasSize.height) / density.density).dp.coerceAtLeast(0.dp)
                    val maxW = (((1f - b.left) * canvasSize.width) / density.density).dp.coerceAtLeast(48.dp)
                    val previewFontSp = ((edit.fontSizePt * scalePtToPx) / density.fontScale / density.density).coerceIn(7f, 34f).sp

                    Box(
                        modifier = Modifier
                            .align(Alignment.TopStart)
                            .padding(start = xDp, top = yDp)
                            .widthIn(max = maxW)
                    ) {
                        if (edit.isDeletion) {
                            Surface(color = Color(0x22B33A3A), shape = RoundedCornerShape(4.dp)) {
                                Text(
                                    text = "Deleted",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = Color(0xFFB33A3A),
                                    modifier = Modifier.padding(horizontal = 4.dp, vertical = 1.dp)
                                )
                            }
                        } else {
                            Text(
                                text = edit.newText,
                                color = Color(edit.colorArgb),
                                fontSize = previewFontSp,
                                lineHeight = (previewFontSp.value * 1.24f).sp,
                                fontWeight = if (edit.fontStyle == PdfTextStyleChoice.BOLD || edit.fontStyle == PdfTextStyleChoice.BOLD_ITALIC) FontWeight.Bold else FontWeight.Normal,
                                fontStyle = if (edit.fontStyle == PdfTextStyleChoice.ITALIC || edit.fontStyle == PdfTextStyleChoice.BOLD_ITALIC) FontStyle.Italic else FontStyle.Normal,
                                fontFamily = when (edit.fontFamily) {
                                    PdfFontFamilyChoice.MONO_UNICODE, PdfFontFamilyChoice.COURIER -> FontFamily.Monospace
                                    PdfFontFamilyChoice.TIMES -> FontFamily.Serif
                                    else -> FontFamily.SansSerif
                                },
                                textAlign = when (edit.alignment) {
                                    PdfTextAlignment.LEFT -> TextAlign.Start
                                    PdfTextAlignment.CENTER -> TextAlign.Center
                                    PdfTextAlignment.RIGHT -> TextAlign.End
                                },
                                modifier = Modifier
                                    .background(pageSurfaceBg.copy(alpha = 0.88f))
                                    .padding(horizontal = 2.dp)
                            )
                        }
                    }
                }
            }

            pageAnnotations.filter {
                it.toolType in listOf(
                    EditorToolType.TEXT_BOX,
                    EditorToolType.DATE_STAMP,
                    EditorToolType.STICKY_NOTE,
                    EditorToolType.PAGE_NUMBERS,
                    EditorToolType.WATERMARK
                )
            }.forEach { op ->
                val xPx = (op.startX * canvasSize.width).toInt()
                val yPx = (op.startY * canvasSize.height).toInt()
                Box(
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .padding(
                            start = (xPx / density.density).dp.coerceAtLeast(0.dp),
                            top = (yPx / density.density).dp.coerceAtLeast(0.dp)
                        )
                ) {
                    when (op.toolType) {
                        EditorToolType.STICKY_NOTE -> {
                            Surface(
                                color = Color(op.colorArgb).copy(alpha = 0.92f),
                                shape = RoundedCornerShape(8.dp),
                                shadowElevation = 2.dp
                            ) {
                                Text(
                                    text = op.text.ifBlank { "Note" },
                                    style = MaterialTheme.typography.labelSmall,
                                    color = Color(0xFF211B16),
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                                )
                            }
                        }
                        EditorToolType.WATERMARK -> {
                            Text(
                                text = op.text,
                                style = MaterialTheme.typography.headlineMedium,
                                color = Color(op.colorArgb).copy(alpha = 0.25f)
                            )
                        }
                        EditorToolType.PAGE_NUMBERS -> {
                            Text(
                                text = op.text.replace("{page}", "${pageIndex + 1}").replace("{total}", "${session.pageCount}"),
                                style = MaterialTheme.typography.labelSmall,
                                color = Color(op.colorArgb)
                            )
                        }
                        else -> {
                            Text(
                                text = op.text,
                                style = MaterialTheme.typography.bodyMedium,
                                color = Color(op.colorArgb)
                            )
                        }
                    }
                }
            }

            if (showPageBadge) {
                Surface(
                    color = Color(0xFF211B16).copy(alpha = 0.55f),
                    shape = RoundedCornerShape(6.dp),
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .padding(8.dp)
                ) {
                    Text(
                        text = "${pageIndex + 1}",
                        style = MaterialTheme.typography.labelSmall,
                        color = Color(0xFFFAF7F2),
                        modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
                    )
                }
            }
        }
    }
}

private fun decodeDownsampledBitmap(file: File, maxDim: Int): Bitmap? {
    if (!file.exists()) return null
    return try {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(file.absolutePath, bounds)
        val w = bounds.outWidth
        val h = bounds.outHeight
        if (w <= 0 || h <= 0) return null
        var sample = 1
        while (w / sample > maxDim || h / sample > maxDim) sample *= 2
        val opts = BitmapFactory.Options().apply {
            inSampleSize = sample
            inPreferredConfig = Bitmap.Config.ARGB_8888
        }
        BitmapFactory.decodeFile(file.absolutePath, opts)
    } catch (_: Throwable) {
        null
    }
}

private fun isDragTool(tool: EditorToolType): Boolean = tool in listOf(
    EditorToolType.PEN,
    EditorToolType.PENCIL,
    EditorToolType.HIGHLIGHT,
    EditorToolType.UNDERLINE,
    EditorToolType.STRIKETHROUGH,
    EditorToolType.ERASER,
    EditorToolType.SHAPE_RECT,
    EditorToolType.SHAPE_CIRCLE,
    EditorToolType.SHAPE_LINE,
    EditorToolType.SHAPE_ARROW,
    EditorToolType.CROP
)

internal fun androidx.compose.ui.graphics.drawscope.DrawScope.drawAnnotationOp(
    op: PdfAnnotationOp,
    cachedBitmaps: Map<String, Bitmap> = emptyMap()
) {
    val color = Color(op.colorArgb)
    val scaleFactor = (size.width / 400f).coerceAtLeast(0.6f)
    val strokePx = op.strokeWidth * scaleFactor

    when (op.toolType) {
        EditorToolType.PEN, EditorToolType.PENCIL, EditorToolType.SIGNATURE -> {
            if (op.points.size >= 2) {
                val path = Path().apply {
                    moveTo(op.points.first().x * size.width, op.points.first().y * size.height)
                    for (i in 1 until op.points.size) {
                        lineTo(op.points[i].x * size.width, op.points[i].y * size.height)
                    }
                }
                val alpha = if (op.toolType == EditorToolType.PENCIL) 0.65f else op.alpha
                drawPath(
                    path = path,
                    color = color.copy(alpha = alpha),
                    style = Stroke(width = strokePx, cap = StrokeCap.Round, join = StrokeJoin.Round)
                )
            }
        }
        EditorToolType.HIGHLIGHT -> {
            if (op.points.size >= 2) {
                val path = Path().apply {
                    moveTo(op.points.first().x * size.width, op.points.first().y * size.height)
                    for (i in 1 until op.points.size) {
                        lineTo(op.points[i].x * size.width, op.points[i].y * size.height)
                    }
                }
                drawPath(
                    path = path,
                    color = color.copy(alpha = 0.35f),
                    style = Stroke(width = (strokePx * 3.2f).coerceIn(10f, 44f), cap = StrokeCap.Butt)
                )
            }
        }
        EditorToolType.UNDERLINE, EditorToolType.STRIKETHROUGH -> {
            val s = op.points.firstOrNull() ?: NormalizedPoint(op.startX, op.startY)
            val e = op.points.lastOrNull() ?: NormalizedPoint(op.endX, op.endY)
            val y = s.y * size.height
            drawLine(
                color = color,
                start = Offset(s.x * size.width, y),
                end = Offset(e.x * size.width, y),
                strokeWidth = strokePx.coerceAtLeast(2.5f)
            )
        }
        EditorToolType.SHAPE_RECT -> {
            val x1 = min(op.startX, op.endX) * size.width
            val y1 = min(op.startY, op.endY) * size.height
            val w = kotlin.math.abs(op.endX - op.startX) * size.width
            val h = kotlin.math.abs(op.endY - op.startY) * size.height
            drawRect(color = color, topLeft = Offset(x1, y1), size = Size(w, h), style = Stroke(width = strokePx))
        }
        EditorToolType.SHAPE_CIRCLE -> {
            val x1 = min(op.startX, op.endX) * size.width
            val y1 = min(op.startY, op.endY) * size.height
            val w = kotlin.math.abs(op.endX - op.startX) * size.width
            val h = kotlin.math.abs(op.endY - op.startY) * size.height
            drawOval(color = color, topLeft = Offset(x1, y1), size = Size(w, h), style = Stroke(width = strokePx))
        }
        EditorToolType.SHAPE_LINE, EditorToolType.SHAPE_ARROW -> {
            val start = Offset(op.startX * size.width, op.startY * size.height)
            val end = Offset(op.endX * size.width, op.endY * size.height)
            drawLine(color = color, start = start, end = end, strokeWidth = strokePx, cap = StrokeCap.Round)
            if (op.toolType == EditorToolType.SHAPE_ARROW) {
                val angle = atan2((end.y - start.y).toDouble(), (end.x - start.x).toDouble())
                val headLen = (strokePx * 4f).coerceIn(14f, 34f)
                val a1 = angle - Math.toRadians(150.0)
                val a2 = angle + Math.toRadians(150.0)
                drawLine(
                    color = color,
                    start = end,
                    end = Offset(end.x + (headLen * cos(a1)).toFloat(), end.y + (headLen * sin(a1)).toFloat()),
                    strokeWidth = strokePx,
                    cap = StrokeCap.Round
                )
                drawLine(
                    color = color,
                    start = end,
                    end = Offset(end.x + (headLen * cos(a2)).toFloat(), end.y + (headLen * sin(a2)).toFloat()),
                    strokeWidth = strokePx,
                    cap = StrokeCap.Round
                )
            }
        }
        EditorToolType.CROP -> {
            val x1 = min(op.startX, op.endX) * size.width
            val y1 = min(op.startY, op.endY) * size.height
            val w = kotlin.math.abs(op.endX - op.startX) * size.width
            val h = kotlin.math.abs(op.endY - op.startY) * size.height
            drawRect(
                color = Color(0xFF7A4B2A),
                topLeft = Offset(x1, y1),
                size = Size(w, h),
                style = Stroke(width = 3f, pathEffect = PathEffect.dashPathEffect(floatArrayOf(12f, 8f), 0f))
            )
        }
        EditorToolType.IMAGE -> {
            val path = op.imagePath ?: return
            val bmp = cachedBitmaps[path]?.takeIf { !it.isRecycled } ?: return
            val x1 = (min(op.startX, op.endX) * size.width).toInt()
            val y1 = (min(op.startY, op.endY) * size.height).toInt()
            val w = (kotlin.math.abs(op.endX - op.startX) * size.width).toInt().coerceAtLeast(48)
            val h = (kotlin.math.abs(op.endY - op.startY) * size.height).toInt().coerceAtLeast(48)
            drawImage(image = bmp.asImageBitmap(), dstOffset = IntOffset(x1, y1), dstSize = IntSize(w, h))
        }
        else -> Unit
    }
}

fun readingThemePageSurfaceColor(theme: ReadingTheme): Color = when (theme) {
    ReadingTheme.ORIGINAL -> Color.White
    ReadingTheme.WARM_PAPER -> Color(0xFFF9F3E7)
    ReadingTheme.CREAM_PAPER -> Color(0xFFF6EEDB)
    ReadingTheme.SEPIA -> Color(0xFFEDE0C8)
    ReadingTheme.NIGHT -> Color(0xFF131211)
    ReadingTheme.DARK -> Color(0xFF211E1B)
    ReadingTheme.HIGH_CONTRAST -> Color.Black
}

fun readingThemeColorMatrixValues(theme: ReadingTheme): FloatArray? = when (theme) {
    ReadingTheme.ORIGINAL -> null
    ReadingTheme.WARM_PAPER -> floatArrayOf(
        0.99f, 0f, 0f, 0f, 2f,
        0f, 0.96f, 0f, 0f, 0f,
        0f, 0f, 0.90f, 0f, -2f,
        0f, 0f, 0f, 1f, 0f
    )
    ReadingTheme.CREAM_PAPER -> floatArrayOf(
        0.97f, 0f, 0f, 0f, 4f,
        0f, 0.94f, 0f, 0f, 1f,
        0f, 0f, 0.85f, 0f, -4f,
        0f, 0f, 0f, 1f, 0f
    )
    ReadingTheme.SEPIA -> floatArrayOf(
        0.94f, 0f, 0f, 0f, 8f,
        0f, 0.88f, 0f, 0f, 3f,
        0f, 0f, 0.76f, 0f, -8f,
        0f, 0f, 0f, 1f, 0f
    )
    ReadingTheme.NIGHT -> floatArrayOf(
        -0.88f, 0f, 0f, 0f, 236f,
        0f, -0.87f, 0f, 0f, 232f,
        0f, 0f, -0.85f, 0f, 224f,
        0f, 0f, 0f, 1f, 0f
    )
    ReadingTheme.DARK -> floatArrayOf(
        -0.80f, 0f, 0f, 0f, 235f,
        0f, -0.79f, 0f, 0f, 230f,
        0f, 0f, -0.76f, 0f, 220f,
        0f, 0f, 0f, 1f, 0f
    )
    ReadingTheme.HIGH_CONTRAST -> floatArrayOf(
        -1.22f, 0f, 0f, 0f, 255f,
        0f, -1.22f, 0f, 0f, 255f,
        0f, 0f, -1.22f, 0f, 255f,
        0f, 0f, 0f, 1f, 0f
    )
}

fun readingThemeColorFilter(theme: ReadingTheme): ColorFilter? {
    val values = readingThemeColorMatrixValues(theme) ?: return null
    return ColorFilter.colorMatrix(ColorMatrix(values))
}

fun readingThemeAndroidColorFilter(theme: ReadingTheme): ColorMatrixColorFilter? {
    val values = readingThemeColorMatrixValues(theme) ?: return null
    return ColorMatrixColorFilter(values)
}
