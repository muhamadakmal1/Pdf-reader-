package com.example.pdfreader.presentation.reader

import android.app.Activity
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.pm.ActivityInfo
import android.net.Uri
import android.view.WindowManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.FormatListBulleted
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.filled.Redo
import androidx.compose.material.icons.automirrored.filled.Undo
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.BookmarkBorder
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Create
import androidx.compose.material.icons.filled.DocumentScanner
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.Fullscreen
import androidx.compose.material.icons.filled.FullscreenExit
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.NoteAdd
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.Save
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.TextFields
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.pdfreader.data.database.entity.NoteEntity
import com.example.pdfreader.domain.model.EditorToolType
import com.example.pdfreader.domain.model.PageLayoutMode
import com.example.pdfreader.domain.model.PdfAnnotationOp
import com.example.pdfreader.domain.model.ReadingDirection
import com.example.pdfreader.domain.model.ReadingOrientation
import com.example.pdfreader.domain.model.UserPreferences
import com.example.pdfreader.utils.FileUtils
import com.example.pdfreader.utils.PdfError
import com.example.ui.theme.AntiqueGold
import com.example.ui.theme.CrimsonRibbon
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.io.File
import java.util.UUID

private val ReaderAnnotationTools = listOf(
    EditorToolType.HIGHLIGHT,
    EditorToolType.UNDERLINE,
    EditorToolType.STRIKETHROUGH,
    EditorToolType.PEN,
    EditorToolType.STICKY_NOTE,
    EditorToolType.ERASER
)

private val InkSwatches = listOf(
    0xFFE6B84CL, // Muted Gold Highlight
    0xFF7A4B2AL, // Warm Saddle Ink
    0xFFB33A3AL, // Crimson Margin Ink
    0xFF3F7D58L, // Forest Sage Ink
    0xFF211B16L  // Espresso Black
)

@Composable
fun ReaderScreen(
    viewModel: ReaderViewModel,
    userPreferences: UserPreferences,
    onBack: () -> Unit,
    onOpenPageOrganizer: (Long) -> Unit = {},
    onOpenNewDocument: (Long) -> Unit = {}
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val scope = rememberCoroutineScope()
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }

    var showAppearanceSheet by remember { mutableStateOf(false) }
    var showNavSheet by remember { mutableStateOf(false) }
    var navSheetInitialTab by remember { mutableIntStateOf(0) }
    var showJumpDialog by remember { mutableStateOf(false) }
    var showInfoDialog by remember { mutableStateOf(false) }
    var showMoreMenu by remember { mutableStateOf(false) }
    var editingNote by remember { mutableStateOf<NoteEntity?>(null) }
    var newNoteInitialExcerpt by remember { mutableStateOf<String?>(null) }
    var showNoteDialog by remember { mutableStateOf(false) }
    var pendingStickyTarget by remember { mutableStateOf<Triple<Int, Float, Float>?>(null) }
    var stickyInputText by remember { mutableStateOf("") }
    var interactionTick by remember { mutableIntStateOf(0) }

    val relinkLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        if (uri != null) viewModel.relinkMissingDocument(uri)
    }

    // Lifecycle-aware foreground reading timer (pauses immediately when app leaves foreground!)
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_RESUME -> viewModel.onReaderResumed()
                Lifecycle.Event.ON_PAUSE, Lifecycle.Event.ON_STOP -> viewModel.onReaderPaused()
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            viewModel.onReaderPaused()
        }
    }

    // Keep screen awake while reading
    DisposableEffect(state.keepScreenAwake) {
        val window = (context as? Activity)?.window
        if (state.keepScreenAwake) {
            window?.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        } else {
            window?.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        }
        onDispose {
            window?.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        }
    }

    // Brightness override
    DisposableEffect(state.brightness) {
        val window = (context as? Activity)?.window
        val lp = window?.attributes
        if (window != null && lp != null) {
            lp.screenBrightness = if (state.brightness < 0f) {
                WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE
            } else {
                state.brightness.coerceIn(0.05f, 1.0f)
            }
            window.attributes = lp
        }
        onDispose {
            val w = (context as? Activity)?.window
            val attr = w?.attributes
            if (w != null && attr != null) {
                attr.screenBrightness = WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE
                w.attributes = attr
            }
        }
    }

    // Screen orientation lock
    LaunchedEffect(state.orientation) {
        val activity = context as? Activity ?: return@LaunchedEffect
        activity.requestedOrientation = when (state.orientation) {
            ReadingOrientation.AUTO -> ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
            ReadingOrientation.PORTRAIT -> ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
            ReadingOrientation.LANDSCAPE -> ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE
        }
    }

    // Auto-hide toolbar after 4.5s of quiet reading
    LaunchedEffect(state.autoHideToolbar, state.isFullScreen, state.isSearchOpen, state.isEditMode, interactionTick) {
        if (state.autoHideToolbar && !state.isFullScreen && !state.isSearchOpen && !state.isEditMode &&
            !showAppearanceSheet && !showNavSheet && !showMoreMenu && state.session != null
        ) {
            delay(4500L)
            viewModel.setFullScreen(true)
        }
    }

    LaunchedEffect(Unit) {
        viewModel.messages.collect { msg -> snackbarHostState.showSnackbar(msg) }
    }

    LaunchedEffect(Unit) {
        viewModel.shareImageEvent.collect { imgFile ->
            val intent = FileUtils.createShareImageIntent(context, imgFile, state.document?.displayName ?: "Book page")
            context.startActivity(Intent.createChooser(intent, "Share Page"))
        }
    }

    val canvasBackground = remember(state.readingTheme, state.customCanvasBgHex) {
        if (state.customCanvasBgHex != 0L) Color(state.customCanvasBgHex)
        else Color(state.readingTheme.canvasColorHex)
    }

    val isCurrentPageBookmarked by remember(state.bookmarks, state.currentPage) {
        derivedStateOf { state.bookmarks.any { it.pageIndex == state.currentPage } }
    }

    fun shareCurrentBook() {
        val doc = state.document ?: return
        val intent = if (doc.isUriBacked) {
            val uri = doc.originalUri?.let { Uri.parse(it) } ?: return
            FileUtils.createShareUriPdfIntent(uri, doc.displayName)
        } else {
            val file = File(doc.filePath)
            if (!file.exists()) {
                scope.launch { snackbarHostState.showSnackbar("File no longer exists on device.") }
                return
            }
            FileUtils.createSharePdfIntent(context, file, doc.displayName)
        }
        context.startActivity(Intent.createChooser(intent, "Share PDF Book"))
    }

    Scaffold(
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        containerColor = canvasBackground,
        snackbarHost = {
            SnackbarHost(
                hostState = snackbarHostState,
                modifier = Modifier.navigationBarsPadding()
            )
        }
    ) { _ ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(canvasBackground)
        ) {
            when {
                state.isLoading -> {
                    Column(
                        modifier = Modifier.align(Alignment.Center),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        CircularProgressIndicator(color = MaterialTheme.colorScheme.primary)
                        Text(
                            "Opening book…",
                            style = MaterialTheme.typography.titleMedium,
                            color = if (state.readingTheme.isDark) Color(0xFFF2EBE0) else MaterialTheme.colorScheme.onBackground
                        )
                    }
                }

                state.error != null -> {
                    val err = state.error!!
                    val isMissing = err is PdfError.FileNotFound || err is PdfError.AccessDenied
                    Column(
                        modifier = Modifier
                            .align(Alignment.Center)
                            .padding(32.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Icon(Icons.Filled.ErrorOutline, null, tint = MaterialTheme.colorScheme.error, modifier = Modifier.size(48.dp))
                        Text(err.userMessage, style = MaterialTheme.typography.titleMedium)
                        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            OutlinedButton(onClick = onBack) { Text("Back to Library") }
                            if (isMissing) {
                                Button(onClick = { relinkLauncher.launch(arrayOf("application/pdf")) }) {
                                    Icon(Icons.Filled.FolderOpen, null, modifier = Modifier.size(18.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text("Relink PDF")
                                }
                            } else {
                                Button(onClick = { viewModel.loadDocument() }) { Text("Retry") }
                            }
                        }
                    }
                }

                state.session != null -> {
                    val session = state.session!!
                    val density = LocalDensity.current

                    // Pinch-to-zoom wrapper when zoom is active
                    var panX by remember(state.currentPage, state.layoutMode) { mutableFloatStateOf(0f) }
                    var panY by remember(state.currentPage, state.layoutMode) { mutableFloatStateOf(0f) }

                    LaunchedEffect(state.zoomScale) {
                        if (state.zoomScale <= 1.02f) {
                            panX = 0f
                            panY = 0f
                        }
                    }

                    val doubleTapZoom = {
                        interactionTick++
                        if (state.zoomScale > 1.25f) {
                            viewModel.setZoomScale(1.0f)
                        } else {
                            viewModel.setZoomScale(2.1f)
                        }
                    }

                    val toggleToolbar = {
                        interactionTick++
                        viewModel.toggleFullScreen()
                    }

                    BoxWithConstraints(
                        modifier = Modifier
                            .fillMaxSize()
                            .pointerInput(state.isEditMode, state.zoomScale) {
                                if (!state.isEditMode) {
                                    detectTransformGestures { _, pan, zoom, _ ->
                                        if (zoom != 1f) {
                                            viewModel.setZoomScale(state.zoomScale * zoom)
                                        }
                                        if (state.zoomScale > 1.05f) {
                                            val maxPanX = size.width * (state.zoomScale - 1f) * 0.55f
                                            val maxPanY = size.height * (state.zoomScale - 1f) * 0.55f
                                            panX = (panX + pan.x).coerceIn(-maxPanX, maxPanX)
                                            panY = (panY + pan.y).coerceIn(-maxPanY, maxPanY)
                                        }
                                    }
                                }
                            }
                    ) {
                        val availableWpx = with(density) { maxWidth.toPx() }
                        val renderWpx = (availableWpx * state.zoomScale.coerceIn(1f, 2.2f)).toInt().coerceIn(540, 1800)

                        val zoomTransformModifier = Modifier
                            .fillMaxSize()
                            .graphicsLayer {
                                if (state.layoutMode != PageLayoutMode.CONTINUOUS_VERTICAL) {
                                    scaleX = state.zoomScale
                                    scaleY = state.zoomScale
                                    translationX = panX
                                    translationY = panY
                                }
                            }

                        // When Edit/Annotate Mode is active, show focused interactive PdfPageView so drawing/highlighting is exact!
                        val effectiveMode = if (state.isEditMode) PageLayoutMode.SINGLE_PAGE else state.layoutMode

                        Box(modifier = zoomTransformModifier) {
                            when (effectiveMode) {
                                PageLayoutMode.PAGE_FLIP_3D -> {
                                    BookPageCurlView(
                                        session = session,
                                        currentPage = state.currentPage,
                                        totalPages = state.totalPages,
                                        documentVersion = state.documentVersion,
                                        readingTheme = state.readingTheme,
                                        readingDirection = state.readingDirection,
                                        turnSpeed = state.pageTurnSpeed,
                                        curlIntensity = state.pageCurlIntensity,
                                        readingMarginsDp = state.readingMarginsDp,
                                        zoomScale = state.zoomScale,
                                        searchMatches = state.searchMatches,
                                        activeMatchIndex = state.activeMatchIndex,
                                        annotations = state.annotations,
                                        onPageCommitted = { newPage -> viewModel.onPageChanged(newPage) },
                                        onToggleToolbar = toggleToolbar,
                                        onDoubleTapZoom = doubleTapZoom
                                    )
                                }

                                PageLayoutMode.CLASSIC_BOOK -> {
                                    ClassicBookSpreadView(
                                        session = session,
                                        currentPage = state.currentPage,
                                        totalPages = state.totalPages,
                                        documentVersion = state.documentVersion,
                                        readingTheme = state.readingTheme,
                                        readingDirection = state.readingDirection,
                                        turnSpeed = state.pageTurnSpeed,
                                        readingMarginsDp = state.readingMarginsDp,
                                        zoomScale = state.zoomScale,
                                        searchMatches = state.searchMatches,
                                        activeMatchIndex = state.activeMatchIndex,
                                        annotations = state.annotations,
                                        onPageChanged = { newPage -> viewModel.onPageChanged(newPage) },
                                        onToggleToolbar = toggleToolbar,
                                        onDoubleTapZoom = doubleTapZoom
                                    )
                                }

                                PageLayoutMode.SINGLE_PAGE -> {
                                    Box(
                                        modifier = Modifier
                                            .fillMaxSize()
                                            .padding(horizontal = state.readingMarginsDp.dp, vertical = 16.dp),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        PdfPageView(
                                            session = session,
                                            pageIndex = state.currentPage,
                                            documentVersion = state.documentVersion,
                                            renderWidthPx = renderWpx,
                                            readingTheme = state.readingTheme,
                                            searchMatches = state.searchMatches,
                                            activeMatchIndex = state.activeMatchIndex,
                                            annotations = state.annotations,
                                            isEditMode = state.isEditMode,
                                            activeTool = state.activeTool,
                                            activeColorArgb = state.activeColorArgb,
                                            strokeWidth = state.strokeWidth,
                                            onAddAnnotation = viewModel::addAnnotation,
                                            onEraseAt = viewModel::eraseAt,
                                            onRequestTextInputAt = { pg, nx, ny, _ ->
                                                pendingStickyTarget = Triple(pg, nx, ny)
                                                stickyInputText = ""
                                            },
                                            onToggleFullScreen = toggleToolbar,
                                            onDoubleTapZoom = doubleTapZoom
                                        )
                                    }
                                }

                                PageLayoutMode.CONTINUOUS_VERTICAL -> {
                                    val listState = rememberLazyListState(initialFirstVisibleItemIndex = state.currentPage)
                                    LaunchedEffect(state.currentPage) {
                                        if (listState.firstVisibleItemIndex != state.currentPage && !listState.isScrollInProgress) {
                                            listState.animateScrollToItem(state.currentPage)
                                        }
                                    }
                                    LaunchedEffect(listState.firstVisibleItemIndex, listState.isScrollInProgress) {
                                        if (listState.isScrollInProgress) {
                                            viewModel.onPageChanged(listState.firstVisibleItemIndex)
                                        }
                                    }
                                    LazyColumn(
                                        state = listState,
                                        contentPadding = PaddingValues(
                                            start = state.readingMarginsDp.dp,
                                            end = state.readingMarginsDp.dp,
                                            top = 78.dp,
                                            bottom = 110.dp
                                        ),
                                        verticalArrangement = Arrangement.spacedBy(state.pageSpacingDp.dp),
                                        modifier = Modifier
                                            .fillMaxSize()
                                            .graphicsLayer {
                                                scaleX = state.zoomScale
                                                scaleY = state.zoomScale
                                                translationX = panX
                                            }
                                    ) {
                                        items(state.totalPages, key = { it }) { pageIdx ->
                                            PdfPageView(
                                                session = session,
                                                pageIndex = pageIdx,
                                                documentVersion = state.documentVersion,
                                                renderWidthPx = renderWpx,
                                                readingTheme = state.readingTheme,
                                                searchMatches = state.searchMatches,
                                                activeMatchIndex = state.activeMatchIndex,
                                                annotations = state.annotations,
                                                isEditMode = state.isEditMode,
                                                activeTool = state.activeTool,
                                                activeColorArgb = state.activeColorArgb,
                                                strokeWidth = state.strokeWidth,
                                                onAddAnnotation = viewModel::addAnnotation,
                                                onEraseAt = viewModel::eraseAt,
                                                onRequestTextInputAt = { pg, nx, ny, _ ->
                                                    pendingStickyTarget = Triple(pg, nx, ny)
                                                    stickyInputText = ""
                                                },
                                                onToggleFullScreen = toggleToolbar,
                                                onDoubleTapZoom = doubleTapZoom
                                            )
                                        }
                                    }
                                }

                                PageLayoutMode.HORIZONTAL_SWIPE -> {
                                    val pagerState = rememberPagerState(
                                        initialPage = state.currentPage.coerceIn(0, (state.totalPages - 1).coerceAtLeast(0)),
                                        pageCount = { state.totalPages }
                                    )
                                    LaunchedEffect(state.currentPage) {
                                        if (pagerState.currentPage != state.currentPage) {
                                            pagerState.animateScrollToPage(state.currentPage)
                                        }
                                    }
                                    LaunchedEffect(pagerState.currentPage) {
                                        viewModel.onPageChanged(pagerState.currentPage)
                                    }
                                    HorizontalPager(
                                        state = pagerState,
                                        reverseLayout = state.readingDirection == ReadingDirection.RTL,
                                        pageSpacing = state.pageSpacingDp.dp,
                                        contentPadding = PaddingValues(horizontal = state.readingMarginsDp.dp, vertical = 16.dp),
                                        modifier = Modifier.fillMaxSize()
                                    ) { pageIdx ->
                                        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                                            PdfPageView(
                                                session = session,
                                                pageIndex = pageIdx,
                                                documentVersion = state.documentVersion,
                                                renderWidthPx = renderWpx,
                                                readingTheme = state.readingTheme,
                                                searchMatches = state.searchMatches,
                                                activeMatchIndex = state.activeMatchIndex,
                                                annotations = state.annotations,
                                                isEditMode = state.isEditMode,
                                                activeTool = state.activeTool,
                                                activeColorArgb = state.activeColorArgb,
                                                strokeWidth = state.strokeWidth,
                                                onAddAnnotation = viewModel::addAnnotation,
                                                onEraseAt = viewModel::eraseAt,
                                                onRequestTextInputAt = { pg, nx, ny, _ ->
                                                    pendingStickyTarget = Triple(pg, nx, ny)
                                                    stickyInputText = ""
                                                },
                                                onToggleFullScreen = toggleToolbar,
                                                onDoubleTapZoom = doubleTapZoom
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }

                    // --- TOP AUTO-HIDING EDITORIAL READING BAR ---
                    AnimatedVisibility(
                        visible = !state.isFullScreen,
                        enter = slideInVertically { -it } + fadeIn(),
                        exit = slideOutVertically { -it } + fadeOut(),
                        modifier = Modifier.align(Alignment.TopCenter)
                    ) {
                        Column(modifier = Modifier.fillMaxWidth()) {
                            Surface(
                                color = MaterialTheme.colorScheme.surface.copy(alpha = 0.94f),
                                tonalElevation = 4.dp,
                                shadowElevation = 4.dp
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .statusBarsPadding()
                                        .padding(horizontal = 6.dp, vertical = 6.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    IconButton(onClick = onBack, modifier = Modifier.testTag("btn_reader_back")) {
                                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back to library")
                                    }
                                    Column(modifier = Modifier.weight(1f).padding(horizontal = 4.dp)) {
                                        Text(
                                            text = FileUtils.cleanBookTitle(state.document?.displayName ?: "Book"),
                                            style = MaterialTheme.typography.titleMedium,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                            Text(
                                                text = state.layoutMode.label,
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.primary
                                            )
                                            if (state.isDocumentScanned) {
                                                Text(
                                                    "· Scanned PDF",
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = MaterialTheme.colorScheme.secondary
                                                )
                                            }
                                        }
                                    }

                                    IconButton(
                                        onClick = { interactionTick++; viewModel.setSearchOpen(!state.isSearchOpen) },
                                        modifier = Modifier.testTag("btn_reader_search")
                                    ) {
                                        Icon(Icons.Filled.Search, contentDescription = "Search inside book")
                                    }

                                    IconButton(
                                        onClick = { interactionTick++; viewModel.toggleBookmarkForCurrentPage() },
                                        modifier = Modifier.testTag("btn_reader_bookmark")
                                    ) {
                                        Icon(
                                            if (isCurrentPageBookmarked) Icons.Filled.Bookmark else Icons.Filled.BookmarkBorder,
                                            contentDescription = "Bookmark page",
                                            tint = if (isCurrentPageBookmarked) CrimsonRibbon else MaterialTheme.colorScheme.onSurface
                                        )
                                    }

                                    IconButton(
                                        onClick = { interactionTick++; showAppearanceSheet = true },
                                        modifier = Modifier.testTag("btn_reader_appearance")
                                    ) {
                                        Icon(Icons.Filled.Palette, contentDescription = "Reading themes and modes")
                                    }

                                    Box {
                                        IconButton(
                                            onClick = { interactionTick++; showMoreMenu = true },
                                            modifier = Modifier.testTag("btn_reader_more")
                                        ) {
                                            Icon(Icons.Filled.MoreVert, contentDescription = "More reading tools")
                                        }
                                        DropdownMenu(
                                            expanded = showMoreMenu,
                                            onDismissRequest = { showMoreMenu = false }
                                        ) {
                                            DropdownMenuItem(
                                                text = { Text("Add Personal Note") },
                                                leadingIcon = { Icon(Icons.Filled.NoteAdd, null) },
                                                onClick = {
                                                    showMoreMenu = false
                                                    editingNote = null
                                                    newNoteInitialExcerpt = null
                                                    showNoteDialog = true
                                                }
                                            )
                                            DropdownMenuItem(
                                                text = { Text(if (state.isEditMode) "Exit Annotate & Draw" else "Highlight & Draw") },
                                                leadingIcon = { Icon(Icons.Filled.Create, null) },
                                                onClick = {
                                                    showMoreMenu = false
                                                    viewModel.setEditMode(!state.isEditMode)
                                                }
                                            )
                                            DropdownMenuItem(
                                                text = { Text("Select & Copy Page Text") },
                                                leadingIcon = { Icon(Icons.Filled.TextFields, null) },
                                                onClick = {
                                                    showMoreMenu = false
                                                    viewModel.extractCurrentPageText()
                                                }
                                            )
                                            DropdownMenuItem(
                                                text = { Text("Run On-Device OCR") },
                                                leadingIcon = { Icon(Icons.Filled.DocumentScanner, null) },
                                                onClick = {
                                                    showMoreMenu = false
                                                    viewModel.runOnDeviceOcrForCurrentPage()
                                                }
                                            )
                                            DropdownMenuItem(
                                                text = { Text("Jump to Page…") },
                                                leadingIcon = { Icon(Icons.AutoMirrored.Filled.FormatListBulleted, null) },
                                                onClick = {
                                                    showMoreMenu = false
                                                    showJumpDialog = true
                                                }
                                            )
                                            DropdownMenuItem(
                                                text = { Text("Share PDF Book") },
                                                leadingIcon = { Icon(Icons.Filled.Share, null) },
                                                onClick = {
                                                    showMoreMenu = false
                                                    shareCurrentBook()
                                                }
                                            )
                                            DropdownMenuItem(
                                                text = { Text("Book Information") },
                                                leadingIcon = { Icon(Icons.Filled.Info, null) },
                                                onClick = {
                                                    showMoreMenu = false
                                                    showInfoDialog = true
                                                }
                                            )
                                        }
                                    }
                                }
                            }

                            // Slide-down In-Book Search Bar
                            AnimatedVisibility(visible = state.isSearchOpen) {
                                Surface(
                                    color = MaterialTheme.colorScheme.surfaceContainer,
                                    tonalElevation = 4.dp,
                                    shadowElevation = 4.dp
                                ) {
                                    Column(modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp)) {
                                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                            OutlinedTextField(
                                                value = state.searchQuery,
                                                onValueChange = viewModel::setSearchQuery,
                                                placeholder = { Text("Search in book…") },
                                                singleLine = true,
                                                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                                                keyboardActions = KeyboardActions(onSearch = { viewModel.performSearch() }),
                                                modifier = Modifier.weight(1f).testTag("input_reader_search")
                                            )
                                            IconButton(onClick = { viewModel.performSearch() }, modifier = Modifier.testTag("btn_execute_search")) {
                                                Icon(Icons.Filled.Search, contentDescription = "Search")
                                            }
                                            IconButton(onClick = { viewModel.setSearchOpen(false) }) {
                                                Icon(Icons.Filled.Close, contentDescription = "Close search")
                                            }
                                        }
                                        if (state.isSearching) {
                                            LinearProgressIndicator(modifier = Modifier.fillMaxWidth().padding(top = 6.dp))
                                        } else if (state.searchMatches.isNotEmpty()) {
                                            Row(
                                                modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
                                                horizontalArrangement = Arrangement.SpaceBetween,
                                                verticalAlignment = Alignment.CenterVertically
                                            ) {
                                                Text(
                                                    "Match ${state.activeMatchIndex + 1} of ${state.searchMatches.size} (p. ${state.searchMatches.getOrNull(state.activeMatchIndex)?.pageIndex?.plus(1) ?: 1})",
                                                    style = MaterialTheme.typography.labelMedium,
                                                    color = MaterialTheme.colorScheme.primary
                                                )
                                                Row {
                                                    IconButton(onClick = viewModel::previousSearchMatch, modifier = Modifier.size(36.dp)) {
                                                        Icon(Icons.Filled.KeyboardArrowUp, contentDescription = "Previous match")
                                                    }
                                                    IconButton(onClick = viewModel::nextSearchMatch, modifier = Modifier.size(36.dp)) {
                                                        Icon(Icons.Filled.KeyboardArrowDown, contentDescription = "Next match")
                                                    }
                                                }
                                            }
                                        } else if (state.scannedPages.isNotEmpty()) {
                                            Row(
                                                modifier = Modifier.fillMaxWidth().padding(top = 6.dp),
                                                horizontalArrangement = Arrangement.SpaceBetween,
                                                verticalAlignment = Alignment.CenterVertically
                                            ) {
                                                Text("Scanned image page — try OCR", style = MaterialTheme.typography.bodySmall)
                                                TextButton(onClick = viewModel::runOnDeviceOcrForCurrentPage) { Text("Run OCR") }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }

                    // --- BOTTOM AUTO-HIDING READING DOCK OR ANNOTATION BAR ---
                    AnimatedVisibility(
                        visible = !state.isFullScreen,
                        enter = slideInVertically { it } + fadeIn(),
                        exit = slideOutVertically { it } + fadeOut(),
                        modifier = Modifier.align(Alignment.BottomCenter)
                    ) {
                        Surface(
                            color = MaterialTheme.colorScheme.surface.copy(alpha = 0.95f),
                            tonalElevation = 6.dp,
                            shadowElevation = 8.dp
                        ) {
                            if (state.isEditMode) {
                                // Clean Annotation & Highlighting Dock
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .navigationBarsPadding()
                                        .padding(horizontal = 12.dp, vertical = 10.dp),
                                    verticalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Text(
                                            "Annotate · Page ${state.currentPage + 1}",
                                            style = MaterialTheme.typography.titleSmall,
                                            color = MaterialTheme.colorScheme.primary
                                        )
                                        Row(verticalAlignment = Alignment.CenterVertically) {
                                            IconButton(onClick = viewModel::undo, enabled = state.canUndo) {
                                                Icon(Icons.AutoMirrored.Filled.Undo, contentDescription = "Undo")
                                            }
                                            IconButton(onClick = viewModel::redo, enabled = state.canRedo) {
                                                Icon(Icons.AutoMirrored.Filled.Redo, contentDescription = "Redo")
                                            }
                                            if (state.annotations.isNotEmpty()) {
                                                TextButton(
                                                    onClick = { viewModel.saveFlattenedAnnotatedCopy() },
                                                    enabled = !state.isSaving
                                                ) {
                                                    Icon(Icons.Filled.Save, null, modifier = Modifier.size(16.dp))
                                                    Spacer(Modifier.width(4.dp))
                                                    Text("Save Copy")
                                                }
                                            }
                                            TextButton(onClick = { viewModel.setEditMode(false) }) { Text("Done") }
                                        }
                                    }
                                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                        items(ReaderAnnotationTools) { tool ->
                                            FilterChip(
                                                selected = state.activeTool == tool,
                                                onClick = { viewModel.selectEditorTool(tool) },
                                                label = { Text(tool.label) }
                                            )
                                        }
                                    }
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                            InkSwatches.forEach { argb ->
                                                Box(
                                                    modifier = Modifier
                                                        .size(26.dp)
                                                        .clip(CircleShape)
                                                        .background(Color(argb))
                                                        .border(
                                                            if (state.activeColorArgb == argb) 2.5.dp else 1.dp,
                                                            if (state.activeColorArgb == argb) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline,
                                                            CircleShape
                                                        )
                                                        .clickable { viewModel.setActiveColor(argb) }
                                                )
                                            }
                                        }
                                        Text(
                                            "Saved locally automatically",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                }
                            } else {
                                // Classic BookFlow Reading Control Bar
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .navigationBarsPadding()
                                        .padding(horizontal = 14.dp, vertical = 8.dp),
                                    verticalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    // Smooth Page Navigation Slider
                                    if (state.totalPages > 1) {
                                        Row(verticalAlignment = Alignment.CenterVertically) {
                                            IconButton(
                                                onClick = { interactionTick++; viewModel.previousPage() },
                                                enabled = state.currentPage > 0,
                                                modifier = Modifier.size(40.dp).testTag("btn_prev_page")
                                            ) {
                                                Icon(Icons.AutoMirrored.Filled.KeyboardArrowLeft, contentDescription = "Previous page")
                                            }
                                            Slider(
                                                value = state.currentPage.toFloat(),
                                                onValueChange = {
                                                    interactionTick++
                                                    viewModel.onPageChanged(it.toInt())
                                                },
                                                valueRange = 0f..(state.totalPages - 1).coerceAtLeast(1).toFloat(),
                                                modifier = Modifier.weight(1f).testTag("slider_page_nav")
                                            )
                                            IconButton(
                                                onClick = { interactionTick++; viewModel.nextPage() },
                                                enabled = state.currentPage < state.totalPages - 1,
                                                modifier = Modifier.size(40.dp).testTag("btn_next_page")
                                            ) {
                                                Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = "Next page")
                                            }
                                        }
                                    }

                                    // Bottom Quick Actions Row: TOC/Pages, Notes, Page Pill (Jump), Annotate, Fullscreen
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Row(horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                                            IconButton(
                                                onClick = {
                                                    interactionTick++
                                                    navSheetInitialTab = if (state.outline.isNotEmpty()) 0 else 1
                                                    showNavSheet = true
                                                },
                                                modifier = Modifier.testTag("btn_reader_toc")
                                            ) {
                                                Icon(Icons.AutoMirrored.Filled.FormatListBulleted, contentDescription = "Contents and pages")
                                            }
                                            IconButton(
                                                onClick = {
                                                    interactionTick++
                                                    navSheetInitialTab = 3
                                                    showNavSheet = true
                                                },
                                                modifier = Modifier.testTag("btn_reader_notes")
                                            ) {
                                                Icon(Icons.Filled.NoteAdd, contentDescription = "Personal notes")
                                            }
                                        }

                                        val pct = if (state.totalPages > 0) ((state.currentPage + 1) * 100 / state.totalPages) else 0
                                        Surface(
                                            onClick = { interactionTick++; showJumpDialog = true },
                                            shape = RoundedCornerShape(16.dp),
                                            color = MaterialTheme.colorScheme.surfaceContainerHigh,
                                            border = BorderStroke(0.5.dp, MaterialTheme.colorScheme.outlineVariant),
                                            modifier = Modifier.testTag("pill_page_indicator")
                                        ) {
                                            Text(
                                                text = "Page ${state.currentPage + 1} of ${state.totalPages}  ·  $pct%",
                                                style = MaterialTheme.typography.labelMedium,
                                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                                            )
                                        }

                                        Row(horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                                            IconButton(
                                                onClick = { interactionTick++; viewModel.setEditMode(true) },
                                                modifier = Modifier.testTag("btn_reader_annotate")
                                            ) {
                                                Icon(Icons.Filled.Edit, contentDescription = "Highlight and draw")
                                            }
                                            IconButton(
                                                onClick = { viewModel.setFullScreen(true) },
                                                modifier = Modifier.testTag("btn_reader_fullscreen")
                                            ) {
                                                Icon(Icons.Filled.Fullscreen, contentDescription = "Full-screen reading")
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }

                    // Subtle thin reading progress bar along very bottom edge during full-screen mode
                    if (state.isFullScreen && userPreferences.showReadingProgressBar && state.totalPages > 0) {
                        val progress = ((state.currentPage + 1).toFloat() / state.totalPages.toFloat()).coerceIn(0f, 1f)
                        LinearProgressIndicator(
                            progress = { progress },
                            color = AntiqueGold.copy(alpha = 0.7f),
                            trackColor = Color.Transparent,
                            modifier = Modifier
                                .align(Alignment.BottomCenter)
                                .fillMaxWidth()
                                .height(2.5.dp)
                        )
                    }
                }
            }
        }
    }

    // --- Dialogs & Bottom Sheets ---

    if (state.requiresPassword) {
        PasswordPromptDialog(
            fileName = FileUtils.cleanBookTitle(state.document?.displayName ?: "Book"),
            errorText = state.passwordError,
            onSubmit = { pwd -> viewModel.loadDocument(password = pwd) },
            onCancel = onBack
        )
    }

    if (showAppearanceSheet) {
        BookAppearanceSheet(
            state = state,
            onSelectLayoutMode = viewModel::setLayoutMode,
            onSelectTheme = viewModel::setReadingTheme,
            onSelectCustomCanvasBg = viewModel::setCustomCanvasBgHex,
            onSetBrightness = viewModel::setBrightness,
            onSetMargins = viewModel::setReadingMarginsDp,
            onSetPageSpacing = viewModel::setPageSpacingDp,
            onSelectDirection = viewModel::setReadingDirection,
            onSelectTurnSpeed = viewModel::setPageTurnSpeed,
            onSetCurlIntensity = viewModel::setPageCurlIntensity,
            onSelectOrientation = viewModel::setOrientation,
            onApplyZoomPreset = viewModel::applyZoomPreset,
            onZoomIn = viewModel::zoomIn,
            onZoomOut = viewModel::zoomOut,
            onToggleAutoHide = viewModel::setAutoHideToolbar,
            onToggleKeepAwake = viewModel::setKeepScreenAwake,
            onDismiss = { showAppearanceSheet = false }
        )
    }

    if (showNavSheet && state.session != null) {
        BookNavigationAndNotesSheet(
            session = state.session!!,
            documentVersion = state.documentVersion,
            currentPage = state.currentPage,
            totalPages = state.totalPages,
            outline = state.outline,
            bookmarks = state.bookmarks,
            notes = state.notes,
            initialTab = navSheetInitialTab,
            onJumpToPage = viewModel::onPageChanged,
            onToggleCurrentBookmark = { viewModel.toggleBookmarkForCurrentPage() },
            onDeleteBookmark = viewModel::deleteBookmark,
            onAddNoteClicked = {
                showNavSheet = false
                editingNote = null
                newNoteInitialExcerpt = null
                showNoteDialog = true
            },
            onEditNote = { note ->
                showNavSheet = false
                editingNote = note
                newNoteInitialExcerpt = note.excerpt
                showNoteDialog = true
            },
            onDeleteNote = viewModel::deletePersonalNote,
            onDismiss = { showNavSheet = false }
        )
    }

    if (showNoteDialog) {
        PersonalNoteEditorDialog(
            pageIndex = editingNote?.pageIndex ?: state.currentPage,
            initialContent = editingNote?.content.orEmpty(),
            initialExcerpt = newNoteInitialExcerpt ?: editingNote?.excerpt.orEmpty(),
            initialColorArgb = editingNote?.colorArgb ?: 0xFFC59A4BL,
            isEditing = editingNote != null,
            onSave = { content, excerpt, color ->
                viewModel.savePersonalNote(
                    content = content,
                    excerpt = excerpt,
                    pageIndex = editingNote?.pageIndex ?: state.currentPage,
                    colorArgb = color,
                    existingId = editingNote?.id ?: 0L
                )
                showNoteDialog = false
                editingNote = null
                newNoteInitialExcerpt = null
            },
            onDismiss = {
                showNoteDialog = false
                editingNote = null
                newNoteInitialExcerpt = null
            }
        )
    }

    if (showJumpDialog && state.totalPages > 0) {
        JumpToPageDialog(
            currentPage = state.currentPage,
            totalPages = state.totalPages,
            onJump = viewModel::onPageChanged,
            onDismiss = { showJumpDialog = false }
        )
    }

    if (showInfoDialog) {
        DocumentInfoDialog(
            metadata = state.metadata,
            fallbackTitle = state.document?.displayName ?: "Book",
            fileSizeBytes = state.document?.fileSizeBytes ?: 0L,
            pageCount = state.totalPages,
            isUriBacked = state.document?.isUriBacked == true,
            onDismiss = { showInfoDialog = false }
        )
    }

    state.extractedPageText?.let { pageText ->
        ExtractedTextAndOcrDialog(
            result = pageText,
            isRunningOcr = state.isRunningOcr,
            onCopyText = { text ->
                val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                cm.setPrimaryClip(ClipData.newPlainText("BookFlow Excerpt", text))
                viewModel.dismissExtractedText()
                scope.launch { snackbarHostState.showSnackbar("Copied page text to clipboard") }
            },
            onSaveAsNote = { excerpt ->
                viewModel.dismissExtractedText()
                editingNote = null
                newNoteInitialExcerpt = excerpt
                showNoteDialog = true
            },
            onRunOcr = viewModel::runOnDeviceOcrForCurrentPage,
            onDismiss = viewModel::dismissExtractedText
        )
    }

    pendingStickyTarget?.let { (pg, nx, ny) ->
        AlertDialog(
            onDismissRequest = { pendingStickyTarget = null },
            title = { Text("Pin Note on Page ${pg + 1}") },
            text = {
                OutlinedTextField(
                    value = stickyInputText,
                    onValueChange = { stickyInputText = it },
                    label = { Text("Note label") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        viewModel.addAnnotation(
                            PdfAnnotationOp(
                                id = UUID.randomUUID().toString(),
                                pageIndex = pg,
                                toolType = EditorToolType.STICKY_NOTE,
                                colorArgb = state.activeColorArgb,
                                startX = nx,
                                startY = ny,
                                endX = (nx + 0.18f).coerceAtMost(0.96f),
                                endY = (ny + 0.08f).coerceAtMost(0.96f),
                                text = stickyInputText.ifBlank { "Note" }
                            )
                        )
                        pendingStickyTarget = null
                    }
                ) { Text("Pin") }
            },
            dismissButton = { TextButton(onClick = { pendingStickyTarget = null }) { Text("Cancel") } }
        )
    }
}
