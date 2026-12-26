package com.example

import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.foundation.background
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.outlined.BookmarkBorder
import androidx.compose.material.icons.outlined.FolderOpen
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavDestination.Companion.hasRoute
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.example.ai.configureAppCheck
import com.example.data.local.ThemeMode
import com.example.ui.FolioViewModel
import com.example.ui.ViewerState
import com.example.ui.navigation.FolioRoute
import com.example.ui.screens.AboutFolioScreen
import com.example.ui.screens.BookmarksScreen
import com.example.ui.screens.DocumentLibraryScreen
import com.example.ui.screens.FavoritesScreen
import com.example.ui.screens.FileInfoScreen
import com.example.ui.screens.HomeDashboardScreen
import com.example.ui.screens.RecentDocumentsScreen
import com.example.ui.screens.SettingsScreen
import com.example.ui.screens.SplashScreen
import com.example.ui.screens.UnsupportedFormatScreen
import com.example.ui.theme.ElectricBlue
import com.example.ui.theme.FolioTheme
import com.example.ui.viewer.DocumentViewerScreen

class MainActivity : ComponentActivity() {
    private val viewModel: FolioViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // Must run before setContent and before accessing viewModel/Firebase AI
        configureAppCheck(this, intent)
        enableEdgeToEdge()

        val initialIntentUris = extractUrisFromIntent(intent)

        setContent {
            val settings by viewModel.userSettings.collectAsStateWithLifecycle()
            val darkTheme = when (settings.themeMode) {
                ThemeMode.SYSTEM -> isSystemInDarkTheme()
                ThemeMode.LIGHT -> false
                ThemeMode.DARK -> true
            }
            val currentDensity = LocalDensity.current
            val scaledDensity = remember(currentDensity, settings.uiScale) {
                Density(
                    density = currentDensity.density,
                    fontScale = currentDensity.fontScale * settings.uiScale.coerceIn(0.85f, 1.35f)
                )
            }

            CompositionLocalProvider(LocalDensity provides scaledDensity) {
                FolioTheme(
                    darkTheme = darkTheme,
                    highContrast = settings.highContrastMode,
                    dyslexiaFont = settings.dyslexiaFont
                ) {
                    FolioAppRoot(
                        viewModel = viewModel,
                        initialIntentUris = initialIntentUris,
                        activityContext = this
                    )
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        val uris = extractUrisFromIntent(intent)
        if (uris.isNotEmpty()) {
            viewModel.importAndOpenUris(uris, openFirst = true) {}
        }
    }

    private fun extractUrisFromIntent(intent: Intent?): List<Uri> {
        if (intent == null) return emptyList()
        return when (intent.action) {
            Intent.ACTION_VIEW -> listOfNotNull(intent.data)
            Intent.ACTION_SEND -> {
                val streamUri = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    intent.getParcelableExtra(Intent.EXTRA_STREAM, Uri::class.java)
                } else {
                    @Suppress("DEPRECATION")
                    intent.getParcelableExtra(Intent.EXTRA_STREAM)
                }
                listOfNotNull(streamUri ?: intent.data)
            }
            else -> emptyList()
        }
    }
}

@Composable
private fun FolioAppRoot(
    viewModel: FolioViewModel,
    initialIntentUris: List<Uri>,
    activityContext: ComponentActivity
) {
    val navController = rememberNavController()
    val snackbarHostState = remember { SnackbarHostState() }

    val settings by viewModel.userSettings.collectAsStateWithLifecycle()
    val allDocs by viewModel.allDocuments.collectAsStateWithLifecycle()
    val filteredDocs by viewModel.filteredLibraryDocuments.collectAsStateWithLifecycle()
    val recentDocs by viewModel.recentDocuments.collectAsStateWithLifecycle()
    val favoriteDocs by viewModel.favoriteDocuments.collectAsStateWithLifecycle()
    val bookmarks by viewModel.allBookmarks.collectAsStateWithLifecycle()
    val folders by viewModel.allFolders.collectAsStateWithLifecycle()
    val filterState by viewModel.filterState.collectAsStateWithLifecycle()
    val viewerState by viewModel.viewerState.collectAsStateWithLifecycle()
    val openTabs by viewModel.openTabs.collectAsStateWithLifecycle()
    val splitSecondarySession by viewModel.splitSecondarySession.collectAsStateWithLifecycle()
    val activeAnnotations by viewModel.activeAnnotations.collectAsStateWithLifecycle()
    val canUndoAnnotation by viewModel.canUndoAnnotation.collectAsStateWithLifecycle()
    val canRedoAnnotation by viewModel.canRedoAnnotation.collectAsStateWithLifecycle()
    val aiState by viewModel.aiState.collectAsStateWithLifecycle()
    val readAloudState by viewModel.readAloudState.collectAsStateWithLifecycle()
    val globalSearchResults by viewModel.globalSearchResults.collectAsStateWithLifecycle()
    val isGlobalSearching by viewModel.isGlobalSearching.collectAsStateWithLifecycle()
    val duplicateGroups by viewModel.duplicateGroups.collectAsStateWithLifecycle()
    val selectedInfoRecord by viewModel.selectedInfoRecord.collectAsStateWithLifecycle()

    var isSessionUnlocked by rememberSaveable { mutableStateOf(false) }
    val needsPinUnlock = settings.autoLockEnabled && settings.sessionLockPin.length >= 4 && !isSessionUnlocked

    val openSingleLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            viewModel.importAndOpenUris(listOf(uri), openFirst = true) {
                navController.navigate(FolioRoute.Viewer)
            }
        }
    }

    val openMultipleLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenMultipleDocuments()
    ) { uris ->
        if (uris.isNotEmpty()) {
            viewModel.importAndOpenUris(uris, openFirst = uris.size == 1) {
                navController.navigate(FolioRoute.Viewer)
            }
        }
    }

    val pickImagesForPdfLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenMultipleDocuments()
    ) { uris ->
        if (uris.isNotEmpty()) {
            viewModel.importImagesAsPdf(uris) {
                navController.navigate(FolioRoute.Viewer)
            }
        }
    }

    val exportCreateLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("*/*")
    ) { uri ->
        if (uri != null) {
            viewModel.writePendingExport(uri)
        }
    }

    fun requestExport(fileName: String, bytes: ByteArray) {
        viewModel.pendingExportBytes = bytes
        viewModel.pendingExportName = fileName
        exportCreateLauncher.launch(fileName)
    }

    LaunchedEffect(Unit) {
        viewModel.snackbarEvents.collect { msg ->
            snackbarHostState.showSnackbar(msg)
        }
    }

    LaunchedEffect(initialIntentUris) {
        if (initialIntentUris.isNotEmpty()) {
            viewModel.importAndOpenUris(initialIntentUris, openFirst = true) {
                navController.navigate(FolioRoute.Viewer)
            }
        }
    }

    val navBackStackEntry by navController.currentBackStackEntryAsState()
    val currentDest = navBackStackEntry?.destination
    val isTopLevel = currentDest?.hasRoute<FolioRoute.Home>() == true ||
        currentDest?.hasRoute<FolioRoute.Library>() == true ||
        currentDest?.hasRoute<FolioRoute.Bookmarks>() == true ||
        currentDest?.hasRoute<FolioRoute.Settings>() == true

    val topDestinations = listOf(
        Triple(FolioRoute.Home, "Home", Icons.Filled.Home to Icons.Outlined.Home),
        Triple(FolioRoute.Library, "Library", Icons.Filled.FolderOpen to Icons.Outlined.FolderOpen),
        Triple(FolioRoute.Bookmarks, "Bookmarks", Icons.Filled.Bookmark to Icons.Outlined.BookmarkBorder),
        Triple(FolioRoute.Settings, "Settings", Icons.Filled.Settings to Icons.Outlined.Settings)
    )

    fun navigateTop(route: FolioRoute) {
        navController.navigate(route) {
            popUpTo(navController.graph.findStartDestination().id) { saveState = true }
            launchSingleTop = true
            restoreState = true
        }
    }

    Box(modifier = Modifier.fillMaxSize()) {
        BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
            val useNavRail = maxWidth >= 600.dp && isTopLevel

            Scaffold(
                snackbarHost = { SnackbarHost(snackbarHostState) },
                contentWindowInsets = WindowInsets.safeDrawing,
                bottomBar = {
                    if (isTopLevel && !useNavRail) {
                        NavigationBar(windowInsets = WindowInsets.navigationBars) {
                            topDestinations.forEach { (route, label, icons) ->
                                val selected = currentDest?.hasRoute(route::class) == true
                                NavigationBarItem(
                                    selected = selected,
                                    onClick = { navigateTop(route) },
                                    icon = {
                                        Icon(
                                            imageVector = if (selected) icons.first else icons.second,
                                            contentDescription = label
                                        )
                                    },
                                    label = { Text(label) },
                                    modifier = Modifier.testTag("nav_${label.lowercase()}")
                                )
                            }
                        }
                    }
                }
            ) { innerPadding ->
                Row(modifier = Modifier.fillMaxSize().padding(innerPadding)) {
                    if (useNavRail) {
                        NavigationRail {
                            topDestinations.forEach { (route, label, icons) ->
                                val selected = currentDest?.hasRoute(route::class) == true
                                NavigationRailItem(
                                    selected = selected,
                                    onClick = { navigateTop(route) },
                                    icon = {
                                        Icon(
                                            imageVector = if (selected) icons.first else icons.second,
                                            contentDescription = label
                                        )
                                    },
                                    label = { Text(label) }
                                )
                            }
                        }
                    }

                    NavHost(
                        navController = navController,
                        startDestination = if (initialIntentUris.isNotEmpty()) FolioRoute.Viewer else FolioRoute.Splash,
                        modifier = Modifier.weight(1f)
                    ) {
                        composable<FolioRoute.Splash> {
                            SplashScreen(
                                onFinished = {
                                    navController.navigate(FolioRoute.Home) {
                                        popUpTo<FolioRoute.Splash> { inclusive = true }
                                    }
                                }
                            )
                        }

                        composable<FolioRoute.Home> {
                            HomeDashboardScreen(
                                recentDocuments = recentDocs,
                                favoriteDocuments = favoriteDocs,
                                totalDocumentCount = allDocs.size,
                                bookmarkCount = bookmarks.size,
                                onOpenPickerSingle = { openSingleLauncher.launch(arrayOf("*/*")) },
                                onOpenPickerMultiple = { openMultipleLauncher.launch(arrayOf("*/*")) },
                                onOpenDocument = { doc ->
                                    viewModel.openRecord(doc) { navController.navigate(FolioRoute.Viewer) }
                                },
                                onToggleFavorite = viewModel::toggleFavorite,
                                onShareDocument = viewModel::shareRecord,
                                onShowFileInfo = { doc ->
                                    viewModel.selectDocumentForInfo(doc)
                                    navController.navigate(FolioRoute.FileInfo)
                                },
                                onNavigateLibrary = { cat ->
                                    viewModel.selectCategory(cat)
                                    navigateTop(FolioRoute.Library)
                                },
                                onNavigateRecents = { navController.navigate(FolioRoute.RecentDocuments) },
                                onNavigateFavorites = { navController.navigate(FolioRoute.Favorites) },
                                onNavigateBookmarks = { navigateTop(FolioRoute.Bookmarks) },
                                onNavigateAbout = { navController.navigate(FolioRoute.About) }
                            )
                        }

                        composable<FolioRoute.Library> {
                            DocumentLibraryScreen(
                                documents = filteredDocs,
                                folders = folders,
                                filterState = filterState,
                                globalSearchResults = globalSearchResults,
                                isGlobalSearching = isGlobalSearching,
                                duplicateGroups = duplicateGroups,
                                onQueryChange = viewModel::updateSearchQuery,
                                onRunGlobalSearch = viewModel::runGlobalSearch,
                                onSelectCategory = viewModel::selectCategory,
                                onSelectFolder = viewModel::selectFolder,
                                onCreateFolder = viewModel::createFolder,
                                onSelectSort = viewModel::setSortOption,
                                onToggleGridView = viewModel::toggleLibraryGridView,
                                onScanDuplicates = viewModel::scanDuplicates,
                                onImportFiles = { openMultipleLauncher.launch(arrayOf("*/*")) },
                                onImportImagesAsPdf = { pickImagesForPdfLauncher.launch(arrayOf("image/*")) },
                                onOpenDocument = { doc ->
                                    viewModel.openRecord(doc) { navController.navigate(FolioRoute.Viewer) }
                                },
                                onToggleFavorite = viewModel::toggleFavorite,
                                onInfo = { doc ->
                                    viewModel.selectDocumentForInfo(doc)
                                    navController.navigate(FolioRoute.FileInfo)
                                },
                                onShare = viewModel::shareRecord,
                                onRename = viewModel::renameDocument,
                                onDuplicate = viewModel::duplicateDocument,
                                onMoveToFolder = viewModel::moveDocumentToFolder,
                                onBatchDelete = viewModel::batchDeleteDocuments,
                                onBatchMove = viewModel::batchMoveDocuments,
                                onDelete = { doc -> viewModel.deleteFromLibrary(doc.id) }
                            )
                        }

                        composable<FolioRoute.Bookmarks> {
                            BookmarksScreen(
                                bookmarks = bookmarks,
                                onOpenBookmark = { bm ->
                                    viewModel.openRecordById(bm.documentId, bm.pageIndex) {
                                        navController.navigate(FolioRoute.Viewer)
                                    }
                                },
                                onDeleteBookmark = { bm -> viewModel.deleteBookmark(bm.id) }
                            )
                        }

                        composable<FolioRoute.Settings> {
                            SettingsScreen(
                                settings = settings,
                                onThemeModeChange = viewModel::setThemeMode,
                                onHighContrastChange = viewModel::setHighContrastMode,
                                onDyslexiaFontChange = viewModel::setDyslexiaFont,
                                onDefaultZoomChange = viewModel::setDefaultZoom,
                                onReaderMarginChange = viewModel::setReaderMarginDp,
                                onUiScaleChange = viewModel::setUiScale,
                                onContinuousScrollChange = viewModel::setContinuousScroll,
                                onPdfViewModeChange = viewModel::setPdfViewMode,
                                onPdfPageThemeChange = viewModel::setPdfPageTheme,
                                onAutoScrollSpeedChange = viewModel::setAutoScrollSpeed,
                                onLineWrapChange = viewModel::setLineWrapText,
                                onLineNumbersChange = viewModel::setShowLineNumbers,
                                onEpubFontSizeChange = viewModel::setEpubFontSize,
                                onEpubLineHeightChange = viewModel::setEpubLineHeight,
                                onEpubReaderThemeChange = viewModel::setEpubReaderTheme,
                                onAutoLockChange = viewModel::setAutoLockEnabled,
                                onSetSessionPin = viewModel::setSessionLockPin,
                                onNavigateRecents = { navController.navigate(FolioRoute.RecentDocuments) },
                                onNavigateFavorites = { navController.navigate(FolioRoute.Favorites) },
                                onNavigateBookmarks = { navigateTop(FolioRoute.Bookmarks) },
                                onClearHistory = viewModel::clearReadingHistory,
                                onClearCache = viewModel::clearCachedData,
                                onClearAllMetadata = viewModel::clearAllStoredMetadata,
                                onNavigateAbout = { navController.navigate(FolioRoute.About) },
                                onOpenWebsite = viewModel::openCompanyWebsite
                            )
                        }

                        composable<FolioRoute.RecentDocuments> {
                            RecentDocumentsScreen(
                                recentDocuments = recentDocs,
                                onBack = { navController.popBackStack() },
                                onClearHistory = viewModel::clearReadingHistory,
                                onOpenDocument = { doc ->
                                    viewModel.openRecord(doc) { navController.navigate(FolioRoute.Viewer) }
                                },
                                onToggleFavorite = viewModel::toggleFavorite,
                                onRemoveRecent = { doc -> viewModel.removeFromRecent(doc.id) },
                                onInfo = { doc ->
                                    viewModel.selectDocumentForInfo(doc)
                                    navController.navigate(FolioRoute.FileInfo)
                                },
                                onShare = viewModel::shareRecord
                            )
                        }

                        composable<FolioRoute.Favorites> {
                            FavoritesScreen(
                                favoriteDocuments = favoriteDocs,
                                onBack = { navController.popBackStack() },
                                onOpenDocument = { doc ->
                                    viewModel.openRecord(doc) { navController.navigate(FolioRoute.Viewer) }
                                },
                                onToggleFavorite = viewModel::toggleFavorite,
                                onInfo = { doc ->
                                    viewModel.selectDocumentForInfo(doc)
                                    navController.navigate(FolioRoute.FileInfo)
                                },
                                onShare = viewModel::shareRecord
                            )
                        }

                        composable<FolioRoute.About> {
                            AboutFolioScreen(
                                onBack = { navController.popBackStack() },
                                onOpenWebsite = viewModel::openCompanyWebsite
                            )
                        }

                        composable<FolioRoute.FileInfo> {
                            FileInfoScreen(
                                record = selectedInfoRecord,
                                onBack = { navController.popBackStack() },
                                onOpenDocument = { doc ->
                                    viewModel.openRecord(doc) { navController.navigate(FolioRoute.Viewer) }
                                },
                                onShare = viewModel::shareRecord,
                                onOpenExternal = viewModel::openRecordExternal
                            )
                        }

                        composable<FolioRoute.Unsupported> {
                            val err = viewerState as? ViewerState.UnsupportedOrError
                            if (err != null) {
                                UnsupportedFormatScreen(
                                    title = err.title,
                                    reason = err.message,
                                    format = err.format,
                                    canOpenExternal = err.record != null || err.source != null,
                                    onOpenExternal = {
                                        err.record?.let { viewModel.openRecordExternal(it) }
                                            ?: err.source?.let { viewModel.openExternal(it) }
                                    },
                                    onBack = { navController.popBackStack() }
                                )
                            }
                        }

                        composable<FolioRoute.Viewer> {
                            DocumentViewerScreen(
                                viewerState = viewerState,
                                settings = settings,
                                openTabs = openTabs,
                                splitSecondarySession = splitSecondarySession,
                                otherLibraryDocs = allDocs,
                                annotations = activeAnnotations,
                                canUndoAnnotation = canUndoAnnotation,
                                canRedoAnnotation = canRedoAnnotation,
                                aiState = aiState,
                                readAloudState = readAloudState,
                                onBack = {
                                    viewModel.closeActiveSession()
                                    navController.popBackStack()
                                },
                                onSwitchTab = viewModel::switchToTab,
                                onCloseTab = viewModel::closeTab,
                                onOpenSplitCompare = viewModel::openSecondaryCompareDocument,
                                onCloseSplitCompare = viewModel::closeSecondaryCompare,
                                onSubmitPassword = viewModel::submitPassword,
                                onPageChanged = viewModel::setCurrentViewerPage,
                                onSearchQuery = viewModel::searchInsideDocument,
                                onNextSearchHit = viewModel::jumpToNextSearchHit,
                                onPrevSearchHit = viewModel::jumpToPrevSearchHit,
                                onToggleFullScreen = viewModel::toggleFullScreen,
                                onToggleFavorite = viewModel::toggleFavorite,
                                onAddBookmark = viewModel::addBookmarkAtCurrentPosition,
                                onAddAnnotation = viewModel::addAnnotation,
                                onDeleteAnnotation = viewModel::deleteAnnotation,
                                onUndoAnnotation = viewModel::undoAnnotation,
                                onRedoAnnotation = viewModel::redoAnnotation,
                                onClearAnnotations = viewModel::clearAnnotationsForCurrentDoc,
                                onRunAiAction = viewModel::runAiAction,
                                onSendAiQuestion = viewModel::sendAiQuestion,
                                onRunAiOcr = viewModel::runAiOcrCurrentPage,
                                onCompareWithDocAi = viewModel::compareWithDocumentAi,
                                onClearAiChat = viewModel::clearAiChat,
                                onToggleReadAloud = viewModel::toggleReadAloudCurrentPage,
                                onSetReadAloudRate = viewModel::setReadAloudRate,
                                onStopReadAloud = viewModel::stopReadAloud,
                                onPrint = { viewModel.printActiveSession(activityContext) },
                                onShare = viewModel::shareActiveSession,
                                onShowFileInfo = { rec ->
                                    viewModel.selectDocumentForInfo(rec)
                                    navController.navigate(FolioRoute.FileInfo)
                                },
                                onOpenExternal = {
                                    when (val vs = viewerState) {
                                        is ViewerState.Ready -> viewModel.openExternal(vs.session.source)
                                        is ViewerState.UnsupportedOrError -> {
                                            vs.record?.let { viewModel.openRecordExternal(it) }
                                                ?: vs.source?.let { viewModel.openExternal(it) }
                                        }
                                        else -> Unit
                                    }
                                },
                                onOpenArchiveEntry = { entryName, bytes ->
                                    viewModel.openArchiveEntry(entryName, bytes) {}
                                },
                                onExportBytes = ::requestExport,
                                onExportAsText = { viewModel.exportActiveAsText(::requestExport) },
                                onExportAsHtml = { viewModel.exportActiveAsHtml(::requestExport) },
                                onExportPagePng = { viewModel.exportActivePagePng(::requestExport) },
                                onConvertToPdf = { viewModel.convertActiveToPdf(::requestExport) },
                                onExportAnnotatedPdf = { viewModel.exportAnnotatedPdf(::requestExport) },
                                onRotateSavePdf = { deg -> viewModel.rotateAndSavePdf(deg, ::requestExport) },
                                onCompressPdf = { viewModel.compressAndSavePdf(::requestExport) },
                                onExtractPages = { spec -> viewModel.extractPdfPages(spec, ::requestExport) },
                                onMergeWithPdfs = { docs -> viewModel.mergeWithOtherPdfs(docs, ::requestExport) },
                                onApplyWatermark = { text, addNums -> viewModel.applyWatermarkAndSave(text, addNums, ::requestExport) },
                                onToggleLineWrap = viewModel::setLineWrapText,
                                onEpubFontSizeChange = viewModel::setEpubFontSize,
                                onEpubThemeChange = viewModel::setEpubReaderTheme,
                                onSetPdfPageTheme = viewModel::setPdfPageTheme,
                                onSetPdfViewMode = viewModel::setPdfViewMode,
                                onToggleAutoScroll = viewModel::toggleAutoScroll,
                                onToggleHighContrast = { viewModel.setHighContrastMode(!settings.highContrastMode) },
                                onToggleDyslexiaFont = { viewModel.setDyslexiaFont(!settings.dyslexiaFont) }
                            )
                        }
                    }
                }
            }
        }

        if (needsPinUnlock) {
            PinLockOverlay(
                expectedPin = settings.sessionLockPin,
                onUnlocked = { isSessionUnlocked = true }
            )
        }
    }
}

@Composable
private fun PinLockOverlay(
    expectedPin: String,
    onUnlocked: () -> Unit
) {
    var input by remember { mutableStateOf("") }
    var error by remember { mutableStateOf(false) }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .padding(28.dp),
        contentAlignment = Alignment.Center
    ) {
        Column(
            modifier = Modifier.widthIn(max = 340.dp).fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Icon(Icons.Filled.Lock, contentDescription = null, tint = ElectricBlue, modifier = Modifier.size(48.dp))
            Text("Folio is Locked", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
            Text(
                "Enter your PIN to access your documents.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            OutlinedTextField(
                value = input,
                onValueChange = {
                    if (it.length <= 6 && it.all(Char::isDigit)) {
                        input = it
                        error = false
                    }
                },
                label = { Text("PIN") },
                isError = error,
                supportingText = if (error) { { Text("Incorrect PIN. Try again.") } } else null,
                visualTransformation = PasswordVisualTransformation(),
                singleLine = true,
                modifier = Modifier.fillMaxWidth().testTag("pin_lock_input")
            )
            Button(
                onClick = {
                    if (input == expectedPin) onUnlocked() else error = true
                },
                enabled = input.isNotEmpty(),
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.fillMaxWidth().testTag("pin_lock_unlock_btn")
            ) {
                Text("Unlock Folio")
            }
            Spacer(modifier = Modifier.height(8.dp))
        }
    }
}
