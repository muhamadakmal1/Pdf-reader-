package com.example.pdfreader

import android.app.Activity
import android.content.Intent
import android.content.pm.ActivityInfo
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.LibraryBooks
import androidx.compose.material.icons.automirrored.outlined.LibraryBooks
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.BarChart
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.outlined.BarChart
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.StarBorder
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavDestination.Companion.hasRoute
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.toRoute
import com.example.pdfreader.data.database.entity.PdfDocumentEntity
import com.example.pdfreader.di.AppContainer
import com.example.pdfreader.domain.model.ReadingOrientation
import com.example.pdfreader.navigation.FavoritesRoute
import com.example.pdfreader.navigation.FilesRoute
import com.example.pdfreader.navigation.HomeRoute
import com.example.pdfreader.navigation.ReaderRoute
import com.example.pdfreader.navigation.SettingsRoute
import com.example.pdfreader.navigation.StatisticsRoute
import com.example.pdfreader.presentation.favorites.FavoritesScreen
import com.example.pdfreader.presentation.files.FilesScreen
import com.example.pdfreader.presentation.home.HomeScreen
import com.example.pdfreader.presentation.home.LibraryViewModel
import com.example.pdfreader.presentation.reader.ReaderScreen
import com.example.pdfreader.presentation.reader.ReaderViewModel
import com.example.pdfreader.presentation.settings.SettingsScreen
import com.example.pdfreader.presentation.settings.SettingsViewModel
import com.example.pdfreader.presentation.statistics.StatisticsScreen
import com.example.pdfreader.utils.FileUtils
import com.example.ui.theme.BookFlowTheme
import kotlinx.coroutines.launch
import java.io.File

private data class TopNavItem(
    val route: Any,
    val label: String,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector,
    val testTag: String
)

private val BookFlowNavItems = listOf(
    TopNavItem(HomeRoute, "Home", Icons.Filled.Home, Icons.Outlined.Home, "nav_home"),
    TopNavItem(FilesRoute, "Library", Icons.AutoMirrored.Filled.LibraryBooks, Icons.AutoMirrored.Outlined.LibraryBooks, "nav_library"),
    TopNavItem(FavoritesRoute, "Favorites", Icons.Filled.Star, Icons.Outlined.StarBorder, "nav_favorites"),
    TopNavItem(StatisticsRoute, "Statistics", Icons.Filled.BarChart, Icons.Outlined.BarChart, "nav_statistics"),
    TopNavItem(SettingsRoute, "Settings", Icons.Filled.Settings, Icons.Outlined.Settings, "nav_settings")
)

@Composable
fun PdfReaderApp(
    container: AppContainer,
    incomingPdfUri: Uri?,
    onIncomingPdfConsumed: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val navController = rememberNavController()
    val snackbarHostState = remember { SnackbarHostState() }

    val libraryViewModel: LibraryViewModel = viewModel(
        factory = LibraryViewModel.Factory(container.libraryRepository)
    )
    val settingsViewModel: SettingsViewModel = viewModel(
        factory = SettingsViewModel.Factory(
            container.appContext,
            container.preferencesRepository,
            container.libraryRepository,
            container.documentEngine
        )
    )

    val libraryState by libraryViewModel.uiState.collectAsStateWithLifecycle()
    val preferences by settingsViewModel.preferences.collectAsStateWithLifecycle()

    // Apply orientation preference safely on Activity
    LaunchedEffect(preferences.defaultOrientation) {
        val activity = context as? Activity ?: return@LaunchedEffect
        activity.requestedOrientation = when (preferences.defaultOrientation) {
            ReadingOrientation.AUTO -> ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
            ReadingOrientation.PORTRAIT -> ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
            ReadingOrientation.LANDSCAPE -> ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE
        }
    }

    // Handle external Open/Share PDF intents automatically
    LaunchedEffect(incomingPdfUri) {
        if (incomingPdfUri != null) {
            libraryViewModel.importPdfs(listOf(incomingPdfUri), folderId = null, openFirst = true)
            onIncomingPdfConsumed()
        }
    }

    LaunchedEffect(Unit) {
        libraryViewModel.messages.collect { msg ->
            snackbarHostState.showSnackbar(msg)
        }
    }

    LaunchedEffect(Unit) {
        libraryViewModel.openDocumentEvent.collect { docId ->
            navController.navigate(ReaderRoute(docId))
        }
    }

    val safImportLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenMultipleDocuments()
    ) { uris ->
        if (uris.isNotEmpty()) {
            libraryViewModel.importPdfs(uris, openFirst = uris.size == 1)
        }
    }

    val navBackStackEntry by navController.currentBackStackEntryAsState()
    val currentDest = navBackStackEntry?.destination
    val isTopLevelScreen = currentDest == null ||
        currentDest.hasRoute<HomeRoute>() ||
        currentDest.hasRoute<FilesRoute>() ||
        currentDest.hasRoute<FavoritesRoute>() ||
        currentDest.hasRoute<StatisticsRoute>() ||
        currentDest.hasRoute<SettingsRoute>()

    val showImportFab = currentDest == null ||
        currentDest.hasRoute<HomeRoute>() ||
        currentDest.hasRoute<FilesRoute>()

    fun shareDocument(doc: PdfDocumentEntity) {
        val intent = if (doc.isUriBacked && !doc.originalUri.isNullOrBlank()) {
            val uri = Uri.parse(doc.originalUri)
            if (!FileUtils.isUriReadable(context, uri)) {
                scope.launch { snackbarHostState.showSnackbar("Original file was moved or permissions expired.") }
                return
            }
            FileUtils.createShareUriPdfIntent(uri, doc.displayName)
        } else {
            val file = File(doc.filePath)
            if (!file.exists()) {
                scope.launch { snackbarHostState.showSnackbar("File no longer exists on device.") }
                return
            }
            FileUtils.createSharePdfIntent(context, file, doc.displayName)
        }
        context.startActivity(Intent.createChooser(intent, "Share PDF"))
    }

    fun navigateTopLevel(route: Any) {
        navController.navigate(route) {
            popUpTo(navController.graph.findStartDestination().id) { saveState = true }
            launchSingleTop = true
            restoreState = true
        }
    }

    BookFlowTheme(themeMode = preferences.themeMode) {
        BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
            val useNavRail = maxWidth >= 680.dp && isTopLevelScreen

            Scaffold(
                contentWindowInsets = if (isTopLevelScreen) WindowInsets.safeDrawing else WindowInsets(0, 0, 0, 0),
                snackbarHost = { SnackbarHost(snackbarHostState) },
                bottomBar = {
                    if (isTopLevelScreen && !useNavRail) {
                        NavigationBar(
                            containerColor = MaterialTheme.colorScheme.surfaceContainerLowest
                        ) {
                            BookFlowNavItems.forEach { item ->
                                val selected = currentDest?.hasRoute(item.route::class) == true
                                NavigationBarItem(
                                    selected = selected,
                                    onClick = { navigateTopLevel(item.route) },
                                    icon = {
                                        Icon(
                                            imageVector = if (selected) item.selectedIcon else item.unselectedIcon,
                                            contentDescription = item.label
                                        )
                                    },
                                    label = { Text(item.label, maxLines = 1) },
                                    modifier = Modifier.testTag(item.testTag)
                                )
                            }
                        }
                    }
                },
                floatingActionButton = {
                    if (showImportFab) {
                        ExtendedFloatingActionButton(
                            onClick = { safImportLauncher.launch(arrayOf("application/pdf")) },
                            icon = { Icon(Icons.Filled.Add, contentDescription = "Import PDF") },
                            text = { Text("Import PDF") },
                            containerColor = MaterialTheme.colorScheme.primary,
                            contentColor = MaterialTheme.colorScheme.onPrimary,
                            modifier = Modifier.testTag("fab_import_pdf")
                        )
                    }
                }
            ) { innerPadding ->
                Row(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(if (isTopLevelScreen) innerPadding else PaddingValues(0.dp))
                ) {
                    if (useNavRail) {
                        NavigationRail(
                            containerColor = MaterialTheme.colorScheme.surfaceContainerLowest
                        ) {
                            BookFlowNavItems.forEach { item ->
                                val selected = currentDest?.hasRoute(item.route::class) == true
                                NavigationRailItem(
                                    selected = selected,
                                    onClick = { navigateTopLevel(item.route) },
                                    icon = {
                                        Icon(
                                            imageVector = if (selected) item.selectedIcon else item.unselectedIcon,
                                            contentDescription = item.label
                                        )
                                    },
                                    label = { Text(item.label) },
                                    modifier = Modifier.testTag(item.testTag)
                                )
                            }
                        }
                    }

                    Box(modifier = Modifier.weight(1f).fillMaxSize()) {
                        NavHost(
                            navController = navController,
                            startDestination = HomeRoute
                        ) {
                            composable<HomeRoute> {
                                HomeScreen(
                                    uiState = libraryState,
                                    onOpenDocument = { id -> navController.navigate(ReaderRoute(id)) },
                                    onImportPdf = { safImportLauncher.launch(arrayOf("application/pdf")) },
                                    onSearchChange = libraryViewModel::setSearchQuery,
                                    onSortSelected = libraryViewModel::setSort,
                                    onToggleViewStyle = libraryViewModel::toggleViewStyle,
                                    onToggleFavoritesFilter = libraryViewModel::toggleFavoritesFilter,
                                    onToggleFavorite = libraryViewModel::toggleFavorite,
                                    onRenameDocument = libraryViewModel::renameDocument,
                                    onCopyDocument = libraryViewModel::copyDocument,
                                    onMoveDocument = libraryViewModel::moveDocument,
                                    onShareDocument = { doc -> shareDocument(doc) },
                                    onDeleteDocument = libraryViewModel::softDeleteDocument,
                                    onNavigateToLibrary = { navigateTopLevel(FilesRoute) },
                                    onNavigateToFavorites = { navigateTopLevel(FavoritesRoute) },
                                    onNavigateToStatistics = { navigateTopLevel(StatisticsRoute) }
                                )
                            }

                            composable<FilesRoute> {
                                val folderDocs = remember(
                                    libraryState.allDocuments,
                                    libraryState.currentFolderId,
                                    libraryState.searchQuery,
                                    libraryState.sortOption,
                                    libraryState.sortDirection
                                ) {
                                    libraryViewModel.sortedDocumentsForFolder(libraryState.currentFolderId)
                                }
                                FilesScreen(
                                    uiState = libraryState,
                                    documentsInCurrentFolder = folderDocs,
                                    onOpenDocument = { id -> navController.navigate(ReaderRoute(id)) },
                                    onImportPdf = { safImportLauncher.launch(arrayOf("application/pdf")) },
                                    onSearchChange = libraryViewModel::setSearchQuery,
                                    onOpenFolder = libraryViewModel::openFolder,
                                    onCreateFolder = libraryViewModel::createFolder,
                                    onDeleteFolder = libraryViewModel::deleteFolder,
                                    onSortSelected = libraryViewModel::setSort,
                                    onToggleViewStyle = libraryViewModel::toggleViewStyle,
                                    onToggleSelection = libraryViewModel::toggleSelection,
                                    onSelectAll = libraryViewModel::selectAll,
                                    onClearSelection = libraryViewModel::clearSelection,
                                    onDeleteSelected = libraryViewModel::softDeleteSelected,
                                    onMoveSelectedToFolder = libraryViewModel::moveSelectedToFolder,
                                    onToggleFavorite = libraryViewModel::toggleFavorite,
                                    onRenameDocument = libraryViewModel::renameDocument,
                                    onMoveDocument = libraryViewModel::moveDocument,
                                    onShareDocument = { doc -> shareDocument(doc) },
                                    onDeleteDocument = libraryViewModel::softDeleteDocument
                                )
                            }

                            composable<FavoritesRoute> {
                                FavoritesScreen(
                                    uiState = libraryState,
                                    onOpenDocument = { id -> navController.navigate(ReaderRoute(id)) },
                                    onToggleViewStyle = libraryViewModel::toggleViewStyle,
                                    onToggleFavorite = libraryViewModel::toggleFavorite,
                                    onRenameDocument = libraryViewModel::renameDocument,
                                    onMoveDocument = libraryViewModel::moveDocument,
                                    onShareDocument = { doc -> shareDocument(doc) },
                                    onDeleteDocument = libraryViewModel::softDeleteDocument,
                                    onRestoreDocument = libraryViewModel::restoreDocument,
                                    onPermanentlyDeleteDocument = libraryViewModel::permanentlyDeleteDocument,
                                    onEmptyTrash = libraryViewModel::emptyTrash
                                )
                            }

                            composable<StatisticsRoute> {
                                StatisticsScreen(
                                    uiState = libraryState,
                                    onOpenDocument = { id -> navController.navigate(ReaderRoute(id)) }
                                )
                            }

                            composable<SettingsRoute> {
                                SettingsScreen(
                                    viewModel = settingsViewModel,
                                    onShowMessage = { msg -> scope.launch { snackbarHostState.showSnackbar(msg) } }
                                )
                            }

                            composable<ReaderRoute> { backStackEntry ->
                                val route = backStackEntry.toRoute<ReaderRoute>()
                                val readerVm: ReaderViewModel = viewModel(
                                    key = "reader_${route.documentId}",
                                    factory = ReaderViewModel.Factory(
                                        appContext = container.appContext,
                                        documentId = route.documentId,
                                        libraryRepository = container.libraryRepository,
                                        preferencesRepository = container.preferencesRepository,
                                        documentEngine = container.documentEngine,
                                        searchEngine = container.searchEngine,
                                        editingEngine = container.editingEngine,
                                        textEditorEngine = container.textEditorEngine
                                    )
                                )
                                ReaderScreen(
                                    viewModel = readerVm,
                                    userPreferences = preferences,
                                    onBack = { navController.popBackStack() },
                                    onOpenNewDocument = { newDocId -> navController.navigate(ReaderRoute(newDocId)) }
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
