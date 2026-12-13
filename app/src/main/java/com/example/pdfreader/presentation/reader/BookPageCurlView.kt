package com.example.pdfreader.presentation.reader

import android.graphics.Bitmap
import android.graphics.LinearGradient
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path as AndroidPath
import android.graphics.RectF
import android.graphics.Shader
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.pointer.pointerInput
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
import kotlinx.coroutines.launch
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Physically-grounded 3D Realistic Page Flip Engine for BookFlow.
 *
 * Renders actual PDF page bitmaps through 4 real paper-curl passes:
 * 1. Underlying next/previous page clipped to the revealed corner region with cast curl shadow.
 * 2. Unfolded portion of the turning page clipped cleanly along the cylindrical crease line
 *    with book-spine gutter shading and concave bend-in shadow.
 * 3. Reflected 3D curled back-face of the turning page (showing subtle real reverse-page
 *    bleed-through on warm paper stock) with cylindrical specular highlight & roll shading.
 * 4. Soft leading-edge curl shadow cast across the lifted flap.
 *
 * Pre-renders adjacent pages asynchronously in LRU cache so turning is completely flicker-free,
 * and supports both LTR and RTL reading directions, touch-dragging, flick completion, and edge taps.
 */
@Composable
fun BookPageCurlView(
    session: PdfSession,
    currentPage: Int,
    totalPages: Int,
    documentVersion: Int,
    readingTheme: ReadingTheme,
    readingDirection: ReadingDirection,
    turnSpeed: PageTurnSpeed,
    curlIntensity: Float,
    readingMarginsDp: Float,
    zoomScale: Float,
    searchMatches: List<SearchMatch>,
    activeMatchIndex: Int,
    annotations: List<PdfAnnotationOp>,
    onPageCommitted: (Int) -> Unit,
    onToggleToolbar: () -> Unit,
    onDoubleTapZoom: () -> Unit,
    modifier: Modifier = Modifier
) {
    val scope = rememberCoroutineScope()
    val density = LocalDensity.current

    var pageDims by remember(currentPage, documentVersion) { mutableStateOf(PageDimensions(595f, 842f)) }
    var renderWidthPx by remember { mutableIntStateOf(1080) }

    // Pre-cached bitmaps for instant, zero-flicker curls
    var currentBitmap by remember(documentVersion) {
        mutableStateOf(session.getCachedBitmap(currentPage, renderWidthPx))
    }
    var nextBitmap by remember(documentVersion) {
        mutableStateOf(if (currentPage + 1 < totalPages) session.getCachedBitmap(currentPage + 1, renderWidthPx) else null)
    }
    var prevBitmap by remember(documentVersion) {
        mutableStateOf(if (currentPage - 1 >= 0) session.getCachedBitmap(currentPage - 1, renderWidthPx) else null)
    }

    LaunchedEffect(session, currentPage, documentVersion, renderWidthPx) {
        pageDims = session.getPageDimensions(currentPage)
        // Render current immediately (uses cache if already pre-rendered)
        session.renderPage(currentPage, renderWidthPx).onSuccess { bmp ->
            currentBitmap = bmp
        }
        // Pre-render next & previous pages in background so curls never flicker
        if (currentPage + 1 < totalPages) {
            session.renderPage(currentPage + 1, renderWidthPx).onSuccess { bmp ->
                nextBitmap = bmp
            }
        } else {
            nextBitmap = null
        }
        if (currentPage - 1 >= 0) {
            session.renderPage(currentPage - 1, renderWidthPx).onSuccess { bmp ->
                prevBitmap = bmp
            }
        } else {
            prevBitmap = null
        }
    }

    // Active curl state:
    // curlDirection = +1 (turning forward to currentPage+1), -1 (turning backward to currentPage-1), 0 (flat)
    var curlDirection by remember { mutableIntStateOf(0) }
    var isDragging by remember { mutableStateOf(false) }
    var dragTouchX by remember { mutableFloatStateOf(0f) }
    var dragTouchY by remember { mutableFloatStateOf(0f) }
    var anchorCornerY by remember { mutableFloatStateOf(0.85f) } // normalized 0..1
    var isAnimating by remember { mutableStateOf(false) }
    val curlProgress = remember { Animatable(0f) }

    val aspectRatio = (pageDims.widthPoints / pageDims.heightPoints.coerceAtLeast(1f)).coerceIn(0.55f, 1.85f)
    val pageBgColor = readingThemePageSurfaceColor(readingTheme)
    val androidFilter = remember(readingTheme) { readingThemeAndroidColorFilter(readingTheme) }
    val isRtl = readingDirection == ReadingDirection.RTL

    fun triggerAnimatedTurn(direction: Int) {
        if (isAnimating) return
        val targetPage = currentPage + direction
        if (targetPage !in 0 until totalPages) return
        scope.launch {
            isAnimating = true
            curlDirection = direction
            anchorCornerY = 0.78f
            curlProgress.snapTo(0.02f)
            curlProgress.animateTo(
                targetValue = 1f,
                animationSpec = tween(durationMillis = turnSpeed.durationMs, easing = FastOutSlowInEasing)
            )
            // Promote bitmap synchronously BEFORE resetting curlProgress so there is zero white flash!
            if (direction > 0 && nextBitmap != null) {
                prevBitmap = currentBitmap
                currentBitmap = nextBitmap
                nextBitmap = session.getCachedBitmap(targetPage + 1, renderWidthPx)
            } else if (direction < 0 && prevBitmap != null) {
                nextBitmap = currentBitmap
                currentBitmap = prevBitmap
                prevBitmap = session.getCachedBitmap(targetPage - 1, renderWidthPx)
            }
            onPageCommitted(targetPage)
            curlProgress.snapTo(0f)
            curlDirection = 0
            isAnimating = false
        }
    }

    BoxWithConstraints(
        modifier = modifier
            .fillMaxSize()
            .padding(horizontal = readingMarginsDp.dp, vertical = (readingMarginsDp * 0.6f).dp),
        contentAlignment = Alignment.Center
    ) {
        val maxWpx = with(density) { maxWidth.toPx() }
        val maxHpx = with(density) { maxHeight.toPx() }
        val targetRenderW = (maxWpx * zoomScale.coerceIn(1f, 2.2f)).toInt().coerceIn(540, 1800)
        LaunchedEffect(targetRenderW) {
            if (abs(targetRenderW - renderWidthPx) > 120) {
                renderWidthPx = targetRenderW
            }
        }

        // Compute largest page rectangle fitting cleanly inside constraints
        val fitByWidthH = maxWpx / aspectRatio
        val pageModifier = if (fitByWidthH <= maxHpx) {
            Modifier
                .fillMaxSize()
                .aspectRatio(aspectRatio, matchHeightConstraintsFirst = false)
        } else {
            Modifier
                .fillMaxSize()
                .aspectRatio(aspectRatio, matchHeightConstraintsFirst = true)
        }

        val currentAnnotations = remember(annotations, currentPage) {
            annotations.filter { it.pageIndex == currentPage || it.applyToAllPages }
        }
        val currentMatches = remember(searchMatches, currentPage) {
            searchMatches.filter { it.pageIndex == currentPage }
        }

        Box(
            modifier = pageModifier
                .shadow(elevation = 10.dp, shape = RoundedCornerShape(4.dp), clip = false)
                .testTag("book_page_curl_surface")
                .pointerInput(currentPage, totalPages, isRtl, zoomScale, isAnimating) {
                    detectTapGestures(
                        onTap = { tapOffset ->
                            if (isAnimating) return@detectTapGestures
                            val w = size.width.toFloat().coerceAtLeast(1f)
                            val nx = tapOffset.x / w
                            when {
                                nx > 0.76f -> triggerAnimatedTurn(if (isRtl) -1 else +1)
                                nx < 0.24f -> triggerAnimatedTurn(if (isRtl) +1 else -1)
                                else -> onToggleToolbar()
                            }
                        },
                        onDoubleTap = { onDoubleTapZoom() }
                    )
                }
                .pointerInput(currentPage, totalPages, isRtl, zoomScale, isAnimating, turnSpeed) {
                    if (zoomScale > 1.08f) return@pointerInput
                    var startX = 0f
                    var totalDx = 0f
                    var lastVelocityX = 0f
                    detectDragGestures(
                        onDragStart = { start ->
                            if (isAnimating) return@detectDragGestures
                            startX = start.x
                            totalDx = 0f
                            lastVelocityX = 0f
                            anchorCornerY = (start.y / size.height.toFloat().coerceAtLeast(1f)).coerceIn(0.15f, 0.92f)
                            dragTouchX = start.x
                            dragTouchY = start.y
                            isDragging = true
                            curlDirection = 0
                        },
                        onDrag = { change, dragAmount ->
                            if (isAnimating || !isDragging) return@detectDragGestures
                            change.consume()
                            val w = size.width.toFloat().coerceAtLeast(1f)
                            val h = size.height.toFloat().coerceAtLeast(1f)
                            totalDx += dragAmount.x
                            lastVelocityX = dragAmount.x
                            dragTouchX = change.position.x.coerceIn(-w * 0.25f, w * 1.15f)
                            dragTouchY = change.position.y.coerceIn(h * 0.04f, h * 0.96f)

                            if (curlDirection == 0 && abs(totalDx) > 10f) {
                                // Leftward drag in LTR = next page (+1); Rightward drag in LTR = prev page (-1)
                                val logicalDir = if (totalDx < 0f) {
                                    if (isRtl) -1 else +1
                                } else {
                                    if (isRtl) +1 else -1
                                }
                                if (currentPage + logicalDir in 0 until totalPages) {
                                    curlDirection = logicalDir
                                }
                            }
                            if (curlDirection != 0) {
                                val visualRightToLeft = (curlDirection > 0 && !isRtl) || (curlDirection < 0 && isRtl)
                                val rawProgress = if (visualRightToLeft) {
                                    ((w - dragTouchX) / (w * 1.05f)).coerceIn(0.01f, 0.98f)
                                } else {
                                    (dragTouchX / (w * 1.05f)).coerceIn(0.01f, 0.98f)
                                }
                                scope.launch { curlProgress.snapTo(rawProgress) }
                            }
                        },
                        onDragEnd = {
                            if (!isDragging) return@detectDragGestures
                            isDragging = false
                            val dir = curlDirection
                            if (dir == 0) return@detectDragGestures

                            val visualRightToLeft = (dir > 0 && !isRtl) || (dir < 0 && isRtl)
                            val flickCommit = if (visualRightToLeft) lastVelocityX < -18f else lastVelocityX > 18f
                            val shouldCommit = (curlProgress.value > 0.30f || flickCommit) &&
                                (currentPage + dir in 0 until totalPages)

                            scope.launch {
                                isAnimating = true
                                if (shouldCommit) {
                                    val targetPage = currentPage + dir
                                    val remainingMs = ((1f - curlProgress.value) * turnSpeed.durationMs).toInt().coerceIn(110, turnSpeed.durationMs)
                                    curlProgress.animateTo(
                                        targetValue = 1f,
                                        animationSpec = tween(durationMillis = remainingMs, easing = FastOutSlowInEasing)
                                    )
                                    if (dir > 0 && nextBitmap != null) {
                                        prevBitmap = currentBitmap
                                        currentBitmap = nextBitmap
                                        nextBitmap = session.getCachedBitmap(targetPage + 1, renderWidthPx)
                                    } else if (dir < 0 && prevBitmap != null) {
                                        nextBitmap = currentBitmap
                                        currentBitmap = prevBitmap
                                        prevBitmap = session.getCachedBitmap(targetPage - 1, renderWidthPx)
                                    }
                                    onPageCommitted(targetPage)
                                } else {
                                    curlProgress.animateTo(
                                        targetValue = 0f,
                                        animationSpec = tween(durationMillis = 220, easing = FastOutSlowInEasing)
                                    )
                                }
                                curlProgress.snapTo(0f)
                                curlDirection = 0
                                isAnimating = false
                            }
                        },
                        onDragCancel = {
                            isDragging = false
                            scope.launch {
                                curlProgress.animateTo(0f, tween(180))
                                curlDirection = 0
                            }
                        }
                    )
                },
            contentAlignment = Alignment.Center
        ) {
            val bmpCurr = currentBitmap
            if (bmpCurr == null || bmpCurr.isRecycled) {
                Surface(
                    modifier = Modifier.fillMaxSize(),
                    color = pageBgColor,
                    shape = RoundedCornerShape(4.dp)
                ) {
                    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator(modifier = Modifier.size(32.dp), strokeWidth = 2.5.dp)
                    }
                }
            } else {
                val p = curlProgress.value
                val dir = curlDirection

                Canvas(modifier = Modifier.fillMaxSize()) {
                    val w = size.width
                    val h = size.height
                    if (w <= 2f || h <= 2f) return@Canvas

                    val dstRect = RectF(0f, 0f, w, h)
                    val pagePaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply {
                        colorFilter = androidFilter
                    }
                    val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                        color = pageBgColor.toArgb()
                    }

                    // Determine top (turning) sheet vs underneath (revealed) sheet
                    val isTurning = dir != 0 && p > 0.005f
                    val turningForward = dir > 0
                    val visualFromRight = (turningForward && !isRtl) || (!turningForward && isRtl)

                    val topBitmap: Bitmap
                    val underBitmap: Bitmap?
                    val effectiveProgress: Float

                    if (!isTurning) {
                        topBitmap = bmpCurr
                        underBitmap = null
                        effectiveProgress = 0f
                    } else if (turningForward) {
                        // Turning current page away to reveal next page underneath
                        topBitmap = bmpCurr
                        underBitmap = nextBitmap?.takeIf { !it.isRecycled }
                        effectiveProgress = p
                    } else {
                        // Pulling previous page back over current page from the spine edge
                        topBitmap = prevBitmap?.takeIf { !it.isRecycled } ?: bmpCurr
                        underBitmap = bmpCurr
                        effectiveProgress = (1f - p).coerceIn(0.005f, 0.995f)
                    }

                    drawIntoCanvas { composeCanvas ->
                        val nc = composeCanvas.nativeCanvas

                        if (!isTurning) {
                            nc.drawRect(dstRect, bgPaint)
                            nc.drawBitmap(topBitmap, null, dstRect, pagePaint)
                            drawSpineGutterShadow(nc, w, h, onLeft = !isRtl, isDarkTheme = readingTheme.isDark)
                        } else {
                            // Physically grounded conical/cylindrical curl fold line
                            val peelFromRightEdge = if (turningForward) visualFromRight else !visualFromRight
                            val cornerX = if (peelFromRightEdge) w else 0f
                            val cornerY = (anchorCornerY * h).coerceIn(h * 0.14f, h * 0.92f)

                            // Compute dragged corner position P along natural curved arc or live finger
                            val pullX: Float
                            val pullY: Float
                            if (isDragging && turningForward) {
                                val minX = if (peelFromRightEdge) -w * 0.65f else w * 0.05f
                                val maxX = if (peelFromRightEdge) w * 0.95f else w * 1.65f
                                pullX = dragTouchX.coerceIn(minX, maxX)
                                val archLift = sin(effectiveProgress * PI).toFloat() * h * 0.08f * curlIntensity
                                pullY = (dragTouchY - archLift).coerceIn(h * 0.05f, h * 0.95f)
                            } else {
                                // Smooth physical arc for animated turns & reverse pull-back
                                val travel = effectiveProgress * (w * 1.85f)
                                pullX = if (peelFromRightEdge) w - travel else travel
                                val arcBow = sin(effectiveProgress * PI).toFloat() * h * 0.14f * curlIntensity
                                pullY = (cornerY - arcBow).coerceIn(h * 0.08f, h * 0.92f)
                            }

                            // Vector from dragged point P to corner C
                            val dx = cornerX - pullX
                            val dy = (cornerY - pullY) * (0.28f + 0.55f * curlIntensity)
                            val dist = hypot(dx, dy).coerceAtLeast(1f)
                            val nx = dx / dist // unit normal pointing toward peeled corner C
                            val ny = dy / dist
                            val tx = -ny       // tangent along crease line
                            val ty = nx

                            // Fold line midpoint M between P and C, clamped so crease stays smoothly inside/across book
                            val mx = (cornerX + pullX) * 0.5f
                            val my = (cornerY + pullY) * 0.5f

                            val diag = sqrt(w * w + h * h) * 1.8f

                            // Build half-plane clip paths split cleanly by the fold crease line (M, T)
                            val pLine1x = mx - tx * diag
                            val pLine1y = my - ty * diag
                            val pLine2x = mx + tx * diag
                            val pLine2y = my + ty * diag

                            // Half-plane on peeled corner side (d > 0) -> Revealed Underneath Page
                            val revealedClip = AndroidPath().apply {
                                moveTo(pLine1x, pLine1y)
                                lineTo(pLine2x, pLine2y)
                                lineTo(pLine2x + nx * diag, pLine2y + ny * diag)
                                lineTo(pLine1x + nx * diag, pLine1y + ny * diag)
                                close()
                            }

                            // Half-plane on spine side (d <= 0) -> Remaining Flat Top Page
                            val flatClip = AndroidPath().apply {
                                moveTo(pLine1x, pLine1y)
                                lineTo(pLine2x, pLine2y)
                                lineTo(pLine2x - nx * diag, pLine2y - ny * diag)
                                lineTo(pLine1x - nx * diag, pLine1y - ny * diag)
                                close()
                            }

                            // PASS 1: Draw Revealed Underneath Page + Cast Shadow from lifted curl roll
                            nc.save()
                            nc.clipPath(revealedClip)
                            nc.drawRect(dstRect, bgPaint)
                            if (underBitmap != null) {
                                nc.drawBitmap(underBitmap, null, dstRect, pagePaint)
                            }
                            drawSpineGutterShadow(nc, w, h, onLeft = !isRtl, isDarkTheme = readingTheme.isDark)

                            // Cast shadow extending from fold crease onto the newly revealed page underneath
                            val castShadowWidth = (w * (0.14f + 0.10f * curlIntensity) * sin(effectiveProgress.coerceIn(0.05f, 0.95f) * PI).toFloat())
                                .coerceIn(18f, w * 0.28f)
                            val castAlpha = ((if (readingTheme.isDark) 0.72f else 0.44f) * curlIntensity).coerceIn(0.18f, 0.75f)
                            val castPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                                shader = LinearGradient(
                                    mx, my,
                                    mx + nx * castShadowWidth, my + ny * castShadowWidth,
                                    intArrayOf(
                                        android.graphics.Color.argb((castAlpha * 255).toInt(), 18, 12, 6),
                                        android.graphics.Color.argb((castAlpha * 110).toInt(), 24, 16, 8),
                                        android.graphics.Color.TRANSPARENT
                                    ),
                                    floatArrayOf(0f, 0.38f, 1f),
                                    Shader.TileMode.CLAMP
                                )
                            }
                            nc.drawRect(dstRect, castPaint)
                            nc.restore()

                            // PASS 2: Draw Unfolded Portion of Turning Page + Concave Bend Shading
                            nc.save()
                            nc.clipPath(flatClip)
                            nc.drawRect(dstRect, bgPaint)
                            nc.drawBitmap(topBitmap, null, dstRect, pagePaint)
                            drawSpineGutterShadow(nc, w, h, onLeft = !isRtl, isDarkTheme = readingTheme.isDark)

                            // Subtle bending-into-crease shading on the flat side approaching the roll
                            val bendWidth = (w * 0.08f * curlIntensity).coerceIn(12f, 64f)
                            val bendPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                                shader = LinearGradient(
                                    mx, my,
                                    mx - nx * bendWidth, my - ny * bendWidth,
                                    intArrayOf(
                                        android.graphics.Color.argb(if (readingTheme.isDark) 95 else 56, 20, 14, 8),
                                        android.graphics.Color.TRANSPARENT
                                    ),
                                    floatArrayOf(0f, 1f),
                                    Shader.TileMode.CLAMP
                                )
                            }
                            nc.drawRect(dstRect, bendPaint)
                            nc.restore()

                            // PASS 3: Draw Reflected 3D Curled Back-Face of Turning Sheet!
                            // Compute exact Householder reflection matrix across line through M with normal N:
                            // x' = x - 2*((x-mx)*nx + (y-my)*ny)*nx
                            // y' = y - 2*((x-mx)*nx + (y-my)*ny)*ny
                            val m00 = 1f - 2f * nx * nx
                            val m01 = -2f * nx * ny
                            val m10 = -2f * nx * ny
                            val m11 = 1f - 2f * ny * ny
                            val dotM = mx * nx + my * ny
                            val m02 = 2f * dotM * nx
                            val m12 = 2f * dotM * ny

                            val reflectMatrix = Matrix().apply {
                                setValues(
                                    floatArrayOf(
                                        m00, m01, m02,
                                        m10, m11, m12,
                                        0f, 0f, 1f
                                    )
                                )
                            }

                            // Reflected page rectangle intersected with flatClip (the lifted flap folds back over the spine side)
                            val reflectedPagePath = AndroidPath().apply {
                                addRect(dstRect, AndroidPath.Direction.CW)
                                transform(reflectMatrix)
                            }

                            // Soft drop shadow cast by the curled flap onto the flat page beneath it
                            nc.save()
                            nc.clipPath(flatClip)
                            val flapShadowWidth = (w * 0.055f * curlIntensity).coerceIn(10f, 44f)
                            val flapShadowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                                color = android.graphics.Color.argb(if (readingTheme.isDark) 110 else 65, 16, 11, 6)
                                style = Paint.Style.STROKE
                                strokeWidth = flapShadowWidth
                            }
                            nc.drawPath(reflectedPagePath, flapShadowPaint)
                            nc.restore()

                            // Clip precisely to the curled back-face polygon
                            nc.save()
                            nc.clipPath(flatClip)
                            nc.clipPath(reflectedPagePath)

                            // Draw faint mirrored back-print of real PDF page (subtle paper translucency!)
                            nc.save()
                            nc.concat(reflectMatrix)
                            val backPageBgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                                color = pageBgColor.toArgb()
                            }
                            nc.drawRect(dstRect, backPageBgPaint)
                            val reversePrintPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply {
                                colorFilter = androidFilter
                                alpha = if (readingTheme.isDark) 58 else 42
                            }
                            nc.drawBitmap(topBitmap, null, dstRect, reversePrintPaint)
                            nc.restore()

                            // Warm paper back-side veil
                            val paperBackColor = if (readingTheme.isDark) {
                                android.graphics.Color.argb(195, 36, 31, 26)
                            } else {
                                android.graphics.Color.argb(192, 246, 239, 226)
                            }
                            nc.drawRect(dstRect, Paint().apply { color = paperBackColor })

                            // PASS 4: Cylindrical 3D Specular Highlight + Roll Shading along the curled sheet!
                            val cylinderRadius = (w * (0.22f + 0.14f * curlIntensity)).coerceIn(48f, w * 0.42f)
                            val cylPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                                shader = LinearGradient(
                                    mx, my,
                                    mx - nx * cylinderRadius, my - ny * cylinderRadius,
                                    intArrayOf(
                                        android.graphics.Color.argb(if (readingTheme.isDark) 165 else 115, 22, 16, 10), // Crease trough
                                        android.graphics.Color.argb(if (readingTheme.isDark) 48 else 95, 255, 250, 240), // Specular curve crest
                                        android.graphics.Color.argb(if (readingTheme.isDark) 20 else 28, 255, 248, 236), // Soft paper highlight
                                        android.graphics.Color.argb(if (readingTheme.isDark) 95 else 52, 32, 24, 16)    // Far lifted edge shading
                                    ),
                                    floatArrayOf(0f, 0.22f, 0.58f, 1f),
                                    Shader.TileMode.CLAMP
                                )
                            }
                            nc.drawRect(dstRect, cylPaint)

                            // Crisp thin paper-edge line along crease
                            val creaseEdgePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                                color = android.graphics.Color.argb(if (readingTheme.isDark) 85 else 55, 255, 250, 242)
                                strokeWidth = 1.6f
                            }
                            nc.drawLine(pLine1x, pLine1y, pLine2x, pLine2y, creaseEdgePaint)
                            nc.restore()
                        }
                    }

                    // Render persisted search highlights & annotations cleanly on the flat page
                    if (!isTurning) {
                        for (match in currentMatches) {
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
                        for (op in currentAnnotations) {
                            drawAnnotationOp(op)
                        }
                    }
                }

                // Subtle editorial page folio corner indicator
                Surface(
                    color = Color(0xFF211B16).copy(alpha = 0.52f),
                    shape = RoundedCornerShape(6.dp),
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .padding(10.dp)
                ) {
                    Text(
                        text = "${currentPage + 1} / $totalPages",
                        style = MaterialTheme.typography.labelSmall,
                        color = Color(0xFFFAF7F2),
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                    )
                }
            }
        }
    }
}

private fun drawSpineGutterShadow(
    canvas: android.graphics.Canvas,
    w: Float,
    h: Float,
    onLeft: Boolean,
    isDarkTheme: Boolean
) {
    val gutterW = (w * 0.048f).coerceIn(12f, 38f)
    val startX = if (onLeft) 0f else w
    val endX = if (onLeft) gutterW else w - gutterW
    val maxAlpha = if (isDarkTheme) 110 else 44
    val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        shader = LinearGradient(
            startX, 0f, endX, 0f,
            intArrayOf(
                android.graphics.Color.argb(maxAlpha, 26, 18, 10),
                android.graphics.Color.argb(maxAlpha / 3, 26, 18, 10),
                android.graphics.Color.TRANSPARENT
            ),
            floatArrayOf(0f, 0.45f, 1f),
            Shader.TileMode.CLAMP
        )
    }
    val rect = if (onLeft) RectF(0f, 0f, gutterW, h) else RectF(w - gutterW, 0f, w, h)
    canvas.drawRect(rect, paint)
}
