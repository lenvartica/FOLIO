package com.example.ui.viewer

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.BookmarkAdd
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.CompareArrows
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Contrast
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FontDownload
import androidx.compose.material.icons.filled.Fullscreen
import androidx.compose.material.icons.filled.FullscreenExit
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.KeyboardCommandKey
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Print
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.outlined.FavoriteBorder
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.InputChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.VerticalDivider
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.ai.AiDocumentAction
import com.example.data.local.AnnotationEntity
import com.example.data.local.DocumentRecordEntity
import com.example.data.local.EpubReaderTheme
import com.example.data.local.PdfPageTheme
import com.example.data.local.PdfViewMode
import com.example.data.local.UserSettings
import com.example.engine.DocumentContent
import com.example.engine.DocumentSession
import com.example.engine.DocumentStats
import com.example.engine.OutlineItem
import com.example.engine.SearchHit
import com.example.platform.ReadAloudState
import com.example.ui.OpenDocumentTab
import com.example.ui.ViewerState
import com.example.ui.components.CommandPaletteDialog
import com.example.ui.components.PaletteCommand
import com.example.ui.screens.UnsupportedFormatScreen
import com.example.ui.theme.ElectricBlue
import com.example.ui.theme.PureWhite

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DocumentViewerScreen(
    viewerState: ViewerState,
    settings: UserSettings,
    openTabs: List<OpenDocumentTab>,
    splitSecondarySession: DocumentSession?,
    otherLibraryDocs: List<DocumentRecordEntity>,
    annotations: List<AnnotationEntity>,
    canUndoAnnotation: Boolean,
    canRedoAnnotation: Boolean,
    aiState: AiSheetState,
    readAloudState: ReadAloudState,
    onBack: () -> Unit,
    onSwitchTab: (OpenDocumentTab) -> Unit,
    onCloseTab: (String) -> Unit,
    onOpenSplitCompare: (DocumentRecordEntity) -> Unit,
    onCloseSplitCompare: () -> Unit,
    onSubmitPassword: (String) -> Unit,
    onPageChanged: (Int) -> Unit,
    onSearchQuery: (String) -> Unit,
    onNextSearchHit: () -> Unit,
    onPrevSearchHit: () -> Unit,
    onToggleFullScreen: () -> Unit,
    onToggleFavorite: (DocumentRecordEntity) -> Unit,
    onAddBookmark: (String, String) -> Unit,
    onAddAnnotation: (AnnotationEntity) -> Unit,
    onDeleteAnnotation: (Long) -> Unit,
    onUndoAnnotation: () -> Unit,
    onRedoAnnotation: () -> Unit,
    onClearAnnotations: () -> Unit,
    onRunAiAction: (AiDocumentAction, String) -> Unit,
    onSendAiQuestion: (String) -> Unit,
    onRunAiOcr: () -> Unit,
    onCompareWithDocAi: (DocumentRecordEntity) -> Unit,
    onClearAiChat: () -> Unit,
    onToggleReadAloud: () -> Unit,
    onSetReadAloudRate: (Float) -> Unit,
    onStopReadAloud: () -> Unit,
    onPrint: () -> Unit,
    onShare: () -> Unit,
    onShowFileInfo: (DocumentRecordEntity) -> Unit,
    onOpenExternal: () -> Unit,
    onOpenArchiveEntry: (String, ByteArray) -> Unit,
    onExportBytes: (String, ByteArray) -> Unit,
    onExportAsText: () -> Unit,
    onExportAsHtml: () -> Unit,
    onExportPagePng: () -> Unit,
    onConvertToPdf: () -> Unit,
    onExportAnnotatedPdf: () -> Unit,
    onRotateSavePdf: (Int) -> Unit,
    onCompressPdf: () -> Unit,
    onExtractPages: (String) -> Unit,
    onMergeWithPdfs: (List<DocumentRecordEntity>) -> Unit,
    onApplyWatermark: (String, Boolean) -> Unit,
    onToggleLineWrap: (Boolean) -> Unit,
    onEpubFontSizeChange: (Float) -> Unit,
    onEpubThemeChange: (EpubReaderTheme) -> Unit,
    onSetPdfPageTheme: (PdfPageTheme) -> Unit,
    onSetPdfViewMode: (PdfViewMode) -> Unit,
    onToggleAutoScroll: () -> Unit,
    onToggleHighContrast: () -> Unit,
    onToggleDyslexiaFont: () -> Unit
) {
    when (viewerState) {
        ViewerState.Idle -> {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text("Select a document from your Library to start reading.")
            }
        }
        is ViewerState.Loading -> {
            Scaffold(
                topBar = {
                    TopAppBar(
                        title = { Text(viewerState.documentName, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                        navigationIcon = {
                            IconButton(onClick = onBack, modifier = Modifier.minimumInteractiveComponentSize()) {
                                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                            }
                        }
                    )
                }
            ) { innerPadding ->
                Column(
                    modifier = Modifier.fillMaxSize().padding(innerPadding),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center
                ) {
                    CircularProgressIndicator(color = ElectricBlue)
                    Spacer(modifier = Modifier.height(14.dp))
                    Text("Opening ${viewerState.documentName}...", style = MaterialTheme.typography.titleSmall)
                }
            }
        }
        is ViewerState.PasswordPrompt -> {
            var pwd by remember { mutableStateOf("") }
            Scaffold(
                topBar = {
                    TopAppBar(
                        title = { Text("Encrypted Document") },
                        navigationIcon = {
                            IconButton(onClick = onBack, modifier = Modifier.minimumInteractiveComponentSize()) {
                                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                            }
                        }
                    )
                }
            ) { innerPadding ->
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(innerPadding)
                        .padding(24.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center
                ) {
                    Icon(Icons.Filled.Lock, contentDescription = null, tint = ElectricBlue, modifier = Modifier.size(48.dp))
                    Spacer(modifier = Modifier.height(14.dp))
                    Text(viewerState.message, style = MaterialTheme.typography.bodyLarge)
                    Spacer(modifier = Modifier.height(14.dp))
                    OutlinedTextField(
                        value = pwd,
                        onValueChange = { pwd = it },
                        label = { Text("Document Password") },
                        visualTransformation = PasswordVisualTransformation(),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Spacer(modifier = Modifier.height(16.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                        OutlinedButton(onClick = onBack, modifier = Modifier.weight(1f)) { Text("Cancel") }
                        Button(
                            onClick = { onSubmitPassword(pwd) },
                            enabled = pwd.isNotEmpty(),
                            modifier = Modifier.weight(1f)
                        ) { Text("Unlock") }
                    }
                }
            }
        }
        is ViewerState.UnsupportedOrError -> {
            UnsupportedFormatScreen(
                title = viewerState.title,
                reason = viewerState.message,
                format = viewerState.format,
                canOpenExternal = viewerState.record != null || viewerState.source != null,
                onOpenExternal = onOpenExternal,
                onBack = onBack
            )
        }
        is ViewerState.Ready -> {
            ReadyViewerScaffold(
                state = viewerState,
                settings = settings,
                openTabs = openTabs,
                splitSecondarySession = splitSecondarySession,
                otherLibraryDocs = otherLibraryDocs,
                annotations = annotations,
                canUndoAnnotation = canUndoAnnotation,
                canRedoAnnotation = canRedoAnnotation,
                aiState = aiState,
                readAloudState = readAloudState,
                onBack = onBack,
                onSwitchTab = onSwitchTab,
                onCloseTab = onCloseTab,
                onOpenSplitCompare = onOpenSplitCompare,
                onCloseSplitCompare = onCloseSplitCompare,
                onPageChanged = onPageChanged,
                onSearchQuery = onSearchQuery,
                onNextSearchHit = onNextSearchHit,
                onPrevSearchHit = onPrevSearchHit,
                onToggleFullScreen = onToggleFullScreen,
                onToggleFavorite = onToggleFavorite,
                onAddBookmark = onAddBookmark,
                onAddAnnotation = onAddAnnotation,
                onDeleteAnnotation = onDeleteAnnotation,
                onUndoAnnotation = onUndoAnnotation,
                onRedoAnnotation = onRedoAnnotation,
                onClearAnnotations = onClearAnnotations,
                onRunAiAction = onRunAiAction,
                onSendAiQuestion = onSendAiQuestion,
                onRunAiOcr = onRunAiOcr,
                onCompareWithDocAi = onCompareWithDocAi,
                onClearAiChat = onClearAiChat,
                onToggleReadAloud = onToggleReadAloud,
                onSetReadAloudRate = onSetReadAloudRate,
                onStopReadAloud = onStopReadAloud,
                onPrint = onPrint,
                onShare = onShare,
                onShowFileInfo = onShowFileInfo,
                onOpenExternal = onOpenExternal,
                onOpenArchiveEntry = onOpenArchiveEntry,
                onExportBytes = onExportBytes,
                onExportAsText = onExportAsText,
                onExportAsHtml = onExportAsHtml,
                onExportPagePng = onExportPagePng,
                onConvertToPdf = onConvertToPdf,
                onExportAnnotatedPdf = onExportAnnotatedPdf,
                onRotateSavePdf = onRotateSavePdf,
                onCompressPdf = onCompressPdf,
                onExtractPages = onExtractPages,
                onMergeWithPdfs = onMergeWithPdfs,
                onApplyWatermark = onApplyWatermark,
                onToggleLineWrap = onToggleLineWrap,
                onEpubFontSizeChange = onEpubFontSizeChange,
                onEpubThemeChange = onEpubThemeChange,
                onSetPdfPageTheme = onSetPdfPageTheme,
                onSetPdfViewMode = onSetPdfViewMode,
                onToggleAutoScroll = onToggleAutoScroll,
                onToggleHighContrast = onToggleHighContrast,
                onToggleDyslexiaFont = onToggleDyslexiaFont
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ReadyViewerScaffold(
    state: ViewerState.Ready,
    settings: UserSettings,
    openTabs: List<OpenDocumentTab>,
    splitSecondarySession: DocumentSession?,
    otherLibraryDocs: List<DocumentRecordEntity>,
    annotations: List<AnnotationEntity>,
    canUndoAnnotation: Boolean,
    canRedoAnnotation: Boolean,
    aiState: AiSheetState,
    readAloudState: ReadAloudState,
    onBack: () -> Unit,
    onSwitchTab: (OpenDocumentTab) -> Unit,
    onCloseTab: (String) -> Unit,
    onOpenSplitCompare: (DocumentRecordEntity) -> Unit,
    onCloseSplitCompare: () -> Unit,
    onPageChanged: (Int) -> Unit,
    onSearchQuery: (String) -> Unit,
    onNextSearchHit: () -> Unit,
    onPrevSearchHit: () -> Unit,
    onToggleFullScreen: () -> Unit,
    onToggleFavorite: (DocumentRecordEntity) -> Unit,
    onAddBookmark: (String, String) -> Unit,
    onAddAnnotation: (AnnotationEntity) -> Unit,
    onDeleteAnnotation: (Long) -> Unit,
    onUndoAnnotation: () -> Unit,
    onRedoAnnotation: () -> Unit,
    onClearAnnotations: () -> Unit,
    onRunAiAction: (AiDocumentAction, String) -> Unit,
    onSendAiQuestion: (String) -> Unit,
    onRunAiOcr: () -> Unit,
    onCompareWithDocAi: (DocumentRecordEntity) -> Unit,
    onClearAiChat: () -> Unit,
    onToggleReadAloud: () -> Unit,
    onSetReadAloudRate: (Float) -> Unit,
    onStopReadAloud: () -> Unit,
    onPrint: () -> Unit,
    onShare: () -> Unit,
    onShowFileInfo: (DocumentRecordEntity) -> Unit,
    onOpenExternal: () -> Unit,
    onOpenArchiveEntry: (String, ByteArray) -> Unit,
    onExportBytes: (String, ByteArray) -> Unit,
    onExportAsText: () -> Unit,
    onExportAsHtml: () -> Unit,
    onExportPagePng: () -> Unit,
    onConvertToPdf: () -> Unit,
    onExportAnnotatedPdf: () -> Unit,
    onRotateSavePdf: (Int) -> Unit,
    onCompressPdf: () -> Unit,
    onExtractPages: (String) -> Unit,
    onMergeWithPdfs: (List<DocumentRecordEntity>) -> Unit,
    onApplyWatermark: (String, Boolean) -> Unit,
    onToggleLineWrap: (Boolean) -> Unit,
    onEpubFontSizeChange: (Float) -> Unit,
    onEpubThemeChange: (EpubReaderTheme) -> Unit,
    onSetPdfPageTheme: (PdfPageTheme) -> Unit,
    onSetPdfViewMode: (PdfViewMode) -> Unit,
    onToggleAutoScroll: () -> Unit,
    onToggleHighContrast: () -> Unit,
    onToggleDyslexiaFont: () -> Unit
) {
    val clipboard = LocalClipboardManager.current
    var searchVisible by remember { mutableStateOf(false) }
    var showOutlineSheet by remember { mutableStateOf(false) }
    var showBookmarkDialog by remember { mutableStateOf(false) }
    var overflowOpen by remember { mutableStateOf(false) }
    var showAiSheet by remember { mutableStateOf(false) }
    var showPdfToolsSheet by remember { mutableStateOf(false) }
    var showCommandPalette by remember { mutableStateOf(false) }
    var showComparePicker by remember { mutableStateOf(false) }
    var isAnnotating by remember { mutableStateOf(false) }
    var activeTool by remember { mutableStateOf(AnnotationTool.HIGHLIGHT) }
    var activeColorHex by remember { mutableStateOf("#FDE047") }
    var showSignatureDialog by remember { mutableStateOf(false) }

    val activeDocId = state.record?.id ?: state.session.source.id
    val isPdf = state.session.content is DocumentContent.PdfContent
    val canOcrCurrentPage = isPdf || state.session.content is DocumentContent.ImageContent
    val stats = state.session.metadata.stats

    val outlineItems = remember(state.session) {
        when (val c = state.session.content) {
            is DocumentContent.PdfContent -> c.outline
            is DocumentContent.RichDocumentContent -> c.outline
            is DocumentContent.TextCodeContent -> c.outline
            is DocumentContent.EbookContent -> c.chapters.map { OutlineItem(it.title, it.index) }
            else -> emptyList()
        }
    }

    val isSearchable = remember(state.session) {
        state.session.content !is DocumentContent.ImageContent &&
            state.session.content !is DocumentContent.UnsupportedContent
    }

    val paletteCommands = remember(state.session, isPdf, readAloudState.isSpeaking, isAnnotating) {
        buildList {
            if (isSearchable) add(PaletteCommand("search", "Search in Document", "Find text across pages", Icons.Filled.Search, "Ctrl+F") { searchVisible = true })
            add(PaletteCommand("ai", "AI Document Assistant", "Summarize, Q&A, translate, flashcards", Icons.Filled.AutoAwesome) { showAiSheet = true })
            add(PaletteCommand("tools", "PDF Studio & Exports", "Convert, compress, merge, watermark", Icons.Filled.Build) { showPdfToolsSheet = true })
            if (isPdf) {
                add(PaletteCommand("annotate", if (isAnnotating) "Exit Annotation Mode" else "Annotate & Sign PDF", "Highlight, draw, sticky notes, redact", Icons.Filled.Edit) { isAnnotating = !isAnnotating })
            }
            add(PaletteCommand("tts", if (readAloudState.isSpeaking) "Stop Read Aloud" else "Read Aloud (TTS)", "Listen to the current page", Icons.AutoMirrored.Filled.VolumeUp) { onToggleReadAloud() })
            add(PaletteCommand("compare", "Side-by-Side Compare", "Open a second document next to this one", Icons.Filled.CompareArrows) { showComparePicker = true })
            add(PaletteCommand("bookmark", "Add Bookmark", "Save current page position", Icons.Filled.BookmarkAdd) { showBookmarkDialog = true })
            add(PaletteCommand("copy_text", "Copy Document Text", "Copy extracted text to clipboard", Icons.Filled.ContentCopy) {
                clipboard.setText(AnnotatedString(state.session.extractPlainText(40_000)))
            })
            add(PaletteCommand("dyslexia", "Toggle Dyslexia Font (Lexend)", "Switch reading typography", Icons.Filled.FontDownload) { onToggleDyslexiaFont() })
            add(PaletteCommand("contrast", "Toggle High-Contrast Theme", "Maximum readability contrast", Icons.Filled.Contrast) { onToggleHighContrast() })
            add(PaletteCommand("fullscreen", "Toggle Full Screen", "Hide toolbars for reading", Icons.Filled.Fullscreen) { onToggleFullScreen() })
            add(PaletteCommand("print", "Print Document", "Send to Android Print Service", Icons.Filled.Print) { onPrint() })
            add(PaletteCommand("share", "Share Document", "Share via Android Sharesheet", Icons.Filled.Share) { onShare() })
        }
    }

    Scaffold(
        modifier = Modifier
            .fillMaxSize()
            .onPreviewKeyEvent { ev ->
                if (ev.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                when {
                    ev.isCtrlPressed && ev.key == Key.F && isSearchable -> {
                        searchVisible = true; true
                    }
                    ev.isCtrlPressed && ev.key == Key.K -> {
                        showCommandPalette = true; true
                    }
                    ev.key == Key.DirectionRight && !searchVisible -> {
                        onPageChanged(state.currentPage + 1); true
                    }
                    ev.key == Key.DirectionLeft && !searchVisible -> {
                        onPageChanged(state.currentPage - 1); true
                    }
                    else -> false
                }
            },
        topBar = {
            if (!state.isFullScreen) {
                TopAppBar(
                    title = {
                        Column {
                            Text(
                                text = state.session.metadata.title ?: state.session.source.displayName,
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = buildString {
                                    append(state.session.source.format.displayName)
                                    if (stats.wordCount > 0) append(" • ${stats.wordCount} words")
                                    if (stats.estimatedReadingMinutes > 0) append(" • ${stats.estimatedReadingMinutes} min")
                                },
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    },
                    navigationIcon = {
                        IconButton(onClick = onBack, modifier = Modifier.minimumInteractiveComponentSize().testTag("viewer_back_button")) {
                            Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                        }
                    },
                    actions = {
                        IconButton(
                            onClick = { showAiSheet = true },
                            modifier = Modifier.minimumInteractiveComponentSize().testTag("viewer_ai_button")
                        ) {
                            Icon(Icons.Filled.AutoAwesome, contentDescription = "AI Assistant", tint = ElectricBlue)
                        }
                        if (isPdf) {
                            IconButton(
                                onClick = { isAnnotating = !isAnnotating },
                                modifier = Modifier.minimumInteractiveComponentSize().testTag("viewer_annotate_button")
                            ) {
                                Icon(
                                    Icons.Filled.Edit,
                                    contentDescription = "Annotate PDF",
                                    tint = if (isAnnotating) ElectricBlue else MaterialTheme.colorScheme.onSurface
                                )
                            }
                        }
                        if (isSearchable) {
                            IconButton(onClick = { searchVisible = !searchVisible }, modifier = Modifier.minimumInteractiveComponentSize().testTag("viewer_search_button")) {
                                Icon(Icons.Filled.Search, contentDescription = "Search inside document")
                            }
                        }
                        Box {
                            IconButton(onClick = { overflowOpen = true }, modifier = Modifier.minimumInteractiveComponentSize().testTag("viewer_overflow_button")) {
                                Icon(Icons.Filled.MoreVert, contentDescription = "More viewer options")
                            }
                            DropdownMenu(expanded = overflowOpen, onDismissRequest = { overflowOpen = false }) {
                                DropdownMenuItem(
                                    text = { Text("PDF Studio & Export") },
                                    leadingIcon = { Icon(Icons.Filled.Build, contentDescription = null) },
                                    onClick = { overflowOpen = false; showPdfToolsSheet = true }
                                )
                                DropdownMenuItem(
                                    text = { Text(if (readAloudState.isSpeaking) "Stop Read Aloud" else "Read Aloud (TTS)") },
                                    leadingIcon = { Icon(if (readAloudState.isSpeaking) Icons.Filled.Stop else Icons.AutoMirrored.Filled.VolumeUp, contentDescription = null) },
                                    onClick = { overflowOpen = false; onToggleReadAloud() }
                                )
                                DropdownMenuItem(
                                    text = { Text("Compare Side-by-Side") },
                                    leadingIcon = { Icon(Icons.Filled.CompareArrows, contentDescription = null) },
                                    onClick = { overflowOpen = false; showComparePicker = true }
                                )
                                DropdownMenuItem(
                                    text = { Text("Command Palette") },
                                    leadingIcon = { Icon(Icons.Filled.KeyboardCommandKey, contentDescription = null) },
                                    onClick = { overflowOpen = false; showCommandPalette = true }
                                )
                                if (outlineItems.isNotEmpty()) {
                                    DropdownMenuItem(
                                        text = { Text("Table of Contents") },
                                        leadingIcon = { Icon(Icons.AutoMirrored.Filled.List, contentDescription = null) },
                                        onClick = { overflowOpen = false; showOutlineSheet = true }
                                    )
                                }
                                DropdownMenuItem(
                                    text = { Text("Add Bookmark") },
                                    leadingIcon = { Icon(Icons.Filled.BookmarkAdd, contentDescription = null) },
                                    onClick = { overflowOpen = false; showBookmarkDialog = true }
                                )
                                DropdownMenuItem(
                                    text = { Text("Copy Extracted Text") },
                                    leadingIcon = { Icon(Icons.Filled.ContentCopy, contentDescription = null) },
                                    onClick = {
                                        overflowOpen = false
                                        clipboard.setText(AnnotatedString(state.session.extractPlainText(40_000)))
                                    }
                                )
                                DropdownMenuItem(
                                    text = { Text("Full Screen") },
                                    leadingIcon = { Icon(Icons.Filled.Fullscreen, contentDescription = null) },
                                    onClick = { overflowOpen = false; onToggleFullScreen() }
                                )
                                state.record?.let { rec ->
                                    DropdownMenuItem(
                                        text = { Text(if (rec.isFavorite) "Remove Favorite" else "Add to Favorites") },
                                        leadingIcon = {
                                            Icon(
                                                if (rec.isFavorite) Icons.Filled.Favorite else Icons.Outlined.FavoriteBorder,
                                                contentDescription = null
                                            )
                                        },
                                        onClick = { overflowOpen = false; onToggleFavorite(rec) }
                                    )
                                    DropdownMenuItem(
                                        text = { Text("File Information") },
                                        leadingIcon = { Icon(Icons.Filled.Info, contentDescription = null) },
                                        onClick = { overflowOpen = false; onShowFileInfo(rec) }
                                    )
                                }
                                DropdownMenuItem(
                                    text = { Text("Share") },
                                    leadingIcon = { Icon(Icons.Filled.Share, contentDescription = null) },
                                    onClick = { overflowOpen = false; onShare() }
                                )
                                DropdownMenuItem(
                                    text = { Text("Print") },
                                    leadingIcon = { Icon(Icons.Filled.Print, contentDescription = null) },
                                    onClick = { overflowOpen = false; onPrint() }
                                )
                            }
                        }
                    }
                )
            }
        },
        floatingActionButton = {
            if (state.isFullScreen) {
                FloatingActionButton(
                    onClick = onToggleFullScreen,
                    containerColor = ElectricBlue,
                    contentColor = PureWhite
                ) {
                    Icon(Icons.Filled.FullscreenExit, contentDescription = "Exit full screen")
                }
            }
        }
    ) { innerPadding ->
        Column(modifier = Modifier.fillMaxSize().padding(innerPadding)) {
            // Open document tabs bar
            AnimatedVisibility(visible = openTabs.size > 1 && !state.isFullScreen) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState())
                        .padding(horizontal = 8.dp, vertical = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    openTabs.forEach { tab ->
                        val selected = tab.id == activeDocId
                        InputChip(
                            selected = selected,
                            onClick = { onSwitchTab(tab) },
                            label = {
                                Text(
                                    "${tab.title.take(18)} (${tab.formatExt})",
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            },
                            trailingIcon = {
                                IconButton(
                                    onClick = { onCloseTab(tab.id) },
                                    modifier = Modifier.size(20.dp)
                                ) {
                                    Icon(Icons.Filled.Close, contentDescription = "Close tab", modifier = Modifier.size(14.dp))
                                }
                            },
                            modifier = Modifier.testTag("viewer_tab_${tab.id}")
                        )
                    }
                }
            }

            // Read Aloud mini control bar
            AnimatedVisibility(visible = readAloudState.isSpeaking && !state.isFullScreen) {
                Surface(
                    tonalElevation = 3.dp,
                    color = MaterialTheme.colorScheme.primaryContainer
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(Icons.AutoMirrored.Filled.VolumeUp, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                        Text(
                            "Reading (${readAloudState.currentChunkIndex + 1}/${readAloudState.totalChunks.coerceAtLeast(1)}) • ${"%.1f".format(readAloudState.speechRate)}x",
                            style = MaterialTheme.typography.labelMedium,
                            modifier = Modifier.weight(1f)
                        )
                        Slider(
                            value = readAloudState.speechRate,
                            onValueChange = onSetReadAloudRate,
                            valueRange = 0.6f..2.2f,
                            modifier = Modifier.width(100.dp)
                        )
                        IconButton(onClick = onStopReadAloud, modifier = Modifier.minimumInteractiveComponentSize()) {
                            Icon(Icons.Filled.Stop, contentDescription = "Stop reading")
                        }
                    }
                }
            }

            // Annotation toolbar
            AnimatedVisibility(visible = isAnnotating && isPdf && !state.isFullScreen) {
                AnnotationToolbar(
                    activeTool = activeTool,
                    activeColorHex = activeColorHex,
                    canUndo = canUndoAnnotation,
                    canRedo = canRedoAnnotation,
                    annotationCount = annotations.count { it.pageIndex == state.currentPage },
                    onSelectTool = { activeTool = it },
                    onSelectColor = { activeColorHex = it },
                    onUndo = onUndoAnnotation,
                    onRedo = onRedoAnnotation,
                    onOpenSignature = { showSignatureDialog = true },
                    onClearPage = onClearAnnotations,
                    onClose = { isAnnotating = false }
                )
            }

            AnimatedVisibility(visible = searchVisible && !state.isFullScreen) {
                SearchInDocumentPanel(
                    query = state.searchQuery,
                    hits = state.searchHits,
                    activeHitIndex = state.activeHitIndex,
                    onQueryChange = onSearchQuery,
                    onPrevHit = onPrevSearchHit,
                    onNextHit = onNextSearchHit,
                    onJumpToHit = { hit -> onPageChanged(hit.sectionIndex) },
                    onClose = { searchVisible = false; onSearchQuery("") }
                )
            }

            Row(modifier = Modifier.weight(1f).fillMaxWidth()) {
                Box(modifier = Modifier.weight(1f).fillMaxHeight()) {
                    when (val content = state.session.content) {
                        is DocumentContent.PdfContent -> PdfDocumentView(
                            content = content,
                            documentId = activeDocId,
                            currentPage = state.currentPage,
                            continuousScroll = settings.continuousScroll,
                            defaultZoom = settings.defaultZoom,
                            pageTheme = settings.pdfPageTheme,
                            viewMode = settings.pdfViewMode,
                            autoScrollEnabled = settings.autoScrollEnabled,
                            autoScrollSpeed = settings.autoScrollSpeed,
                            annotations = annotations,
                            isAnnotating = isAnnotating,
                            activeAnnotationTool = activeTool,
                            activeAnnotationColorHex = activeColorHex,
                            onPageThemeChange = onSetPdfPageTheme,
                            onViewModeChange = onSetPdfViewMode,
                            onToggleAutoScroll = onToggleAutoScroll,
                            onRunAiOcr = {
                                showAiSheet = true
                                onRunAiOcr()
                            },
                            onAddAnnotation = onAddAnnotation,
                            onDeleteAnnotation = onDeleteAnnotation,
                            onPageChanged = onPageChanged
                        )
                        is DocumentContent.RichDocumentContent -> RichDocumentView(
                            content = content,
                            currentSection = state.currentPage,
                            defaultZoom = settings.defaultZoom,
                            onSectionChanged = onPageChanged
                        )
                        is DocumentContent.SpreadsheetContent -> SpreadsheetView(
                            content = content,
                            activeSheetIndex = state.currentPage,
                            onSheetChanged = onPageChanged,
                            onExportCsv = { fileName, csv -> onExportBytes(fileName, csv.toByteArray(Charsets.UTF_8)) }
                        )
                        is DocumentContent.PresentationContent -> PresentationView(
                            content = content,
                            currentSlideIndex = state.currentPage,
                            onSlideChanged = onPageChanged
                        )
                        is DocumentContent.EbookContent -> EbookView(
                            content = content,
                            currentChapter = state.currentPage,
                            settings = settings,
                            onChapterChanged = onPageChanged,
                            onFontSizeChange = onEpubFontSizeChange,
                            onThemeChange = onEpubThemeChange
                        )
                        is DocumentContent.TextCodeContent -> TextCodeView(
                            content = content,
                            settings = settings,
                            onToggleLineWrap = onToggleLineWrap
                        )
                        is DocumentContent.ImageContent -> ImageView(
                            content = content,
                            currentPage = state.currentPage,
                            onPageChanged = onPageChanged
                        )
                        is DocumentContent.ArchiveContent -> ArchiveView(
                            content = content,
                            onOpenEntry = onOpenArchiveEntry,
                            onExtractEntry = onExportBytes
                        )
                        is DocumentContent.UnsupportedContent -> UnsupportedFormatScreen(
                            title = state.session.source.displayName,
                            reason = content.reason,
                            format = content.format,
                            canOpenExternal = content.canOpenExternally,
                            onOpenExternal = onOpenExternal,
                            onBack = onBack
                        )
                    }
                }

                // Side-by-side Split Compare pane
                if (splitSecondarySession != null) {
                    VerticalDivider(thickness = 2.dp, color = MaterialTheme.colorScheme.outlineVariant)
                    Column(modifier = Modifier.weight(1f).fillMaxHeight()) {
                        Surface(color = MaterialTheme.colorScheme.surfaceContainerHigh) {
                            Row(
                                modifier = Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 4.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = splitSecondarySession.source.displayName,
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f)
                                )
                                IconButton(onClick = onCloseSplitCompare, modifier = Modifier.minimumInteractiveComponentSize()) {
                                    Icon(Icons.Filled.Close, contentDescription = "Close compare pane")
                                }
                            }
                        }
                        val secondaryText = remember(splitSecondarySession) {
                            splitSecondarySession.extractPlainText(35_000)
                        }
                        SelectionContainer(
                            modifier = Modifier
                                .fillMaxSize()
                                .verticalScroll(rememberScrollState())
                                .padding(12.dp)
                        ) {
                            Text(
                                text = secondaryText.ifBlank { "No embedded text found in compared document." },
                                style = MaterialTheme.typography.bodySmall
                            )
                        }
                    }
                }
            }
        }
    }

    if (showOutlineSheet) {
        ModalBottomSheet(onDismissRequest = { showOutlineSheet = false }) {
            Column(modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp)) {
                Text("Table of Contents", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                Spacer(modifier = Modifier.height(8.dp))
                LazyColumn(modifier = Modifier.heightIn(max = 360.dp)) {
                    items(outlineItems) { item ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    onPageChanged(item.targetIndex)
                                    showOutlineSheet = false
                                }
                                .padding(start = (item.level * 14).dp, top = 10.dp, bottom = 10.dp)
                        ) {
                            Text(item.title, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
                            Text("${item.targetIndex + 1}", style = MaterialTheme.typography.labelSmall, color = ElectricBlue)
                        }
                        HorizontalDivider()
                    }
                }
                Spacer(modifier = Modifier.height(16.dp))
            }
        }
    }

    if (showBookmarkDialog) {
        var label by remember { mutableStateOf("Position ${state.currentPage + 1}") }
        var note by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showBookmarkDialog = false },
            title = { Text("Save Bookmark") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedTextField(value = label, onValueChange = { label = it }, label = { Text("Label") }, singleLine = true)
                    OutlinedTextField(value = note, onValueChange = { note = it }, label = { Text("Note (optional)") })
                }
            },
            confirmButton = {
                TextButton(onClick = { showBookmarkDialog = false; onAddBookmark(label, note) }) {
                    Text("Save")
                }
            },
            dismissButton = {
                TextButton(onClick = { showBookmarkDialog = false }) { Text("Cancel") }
            }
        )
    }

    if (showSignatureDialog) {
        SignaturePadDialog(
            onDismiss = { showSignatureDialog = false },
            onSaveSignature = { pathData ->
                onAddAnnotation(
                    AnnotationEntity(
                        documentId = activeDocId,
                        pageIndex = state.currentPage,
                        type = AnnotationTool.SIGNATURE.typeKey,
                        colorHex = "#0F172A",
                        pathData = pathData
                    )
                )
            }
        )
    }

    if (showAiSheet) {
        AiAssistantSheet(
            documentTitle = state.session.metadata.title ?: state.session.source.displayName,
            state = aiState,
            canOcrCurrentPage = canOcrCurrentPage,
            otherDocuments = otherLibraryDocs.filter { it.id != activeDocId },
            onRunAction = onRunAiAction,
            onSendQuestion = onSendAiQuestion,
            onRunOcrCurrentPage = onRunAiOcr,
            onCompareWithDocument = onCompareWithDocAi,
            onClearChat = onClearAiChat,
            onDismiss = { showAiSheet = false }
        )
    }

    if (showPdfToolsSheet) {
        PdfToolsSheet(
            isPdf = isPdf,
            pageCount = state.session.metadata.pageCount.coerceAtLeast(1),
            currentPageIndex = state.currentPage,
            stats = stats,
            annotationCount = annotations.size,
            otherPdfDocs = otherLibraryDocs.filter { it.id != activeDocId && it.extension.equals("pdf", ignoreCase = true) },
            onExportToText = onExportAsText,
            onExportToHtml = onExportAsHtml,
            onExportPagePng = onExportPagePng,
            onConvertDocToPdf = onConvertToPdf,
            onExportAnnotatedPdf = onExportAnnotatedPdf,
            onRotateSavePdf = onRotateSavePdf,
            onCompressPdf = onCompressPdf,
            onExtractPages = onExtractPages,
            onMergeWithDocs = onMergeWithPdfs,
            onApplyWatermark = onApplyWatermark,
            onDismiss = { showPdfToolsSheet = false }
        )
    }

    if (showComparePicker) {
        val candidates = otherLibraryDocs.filter { it.id != activeDocId }
        AlertDialog(
            onDismissRequest = { showComparePicker = false },
            title = { Text("Compare With Document") },
            text = {
                if (candidates.isEmpty()) {
                    Text("Import another document into your Library to compare side by side.")
                } else {
                    LazyColumn(modifier = Modifier.heightIn(max = 280.dp)) {
                        items(candidates, key = { it.id }) { doc ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable {
                                        showComparePicker = false
                                        onOpenSplitCompare(doc)
                                    }
                                    .padding(vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(doc.displayName, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                                Text(doc.extension.uppercase(), style = MaterialTheme.typography.labelSmall, color = ElectricBlue)
                            }
                            HorizontalDivider()
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showComparePicker = false }) { Text("Close") }
            }
        )
    }

    if (showCommandPalette) {
        CommandPaletteDialog(
            commands = paletteCommands,
            onDismiss = { showCommandPalette = false }
        )
    }
}

@Composable
private fun SearchInDocumentPanel(
    query: String,
    hits: List<SearchHit>,
    activeHitIndex: Int,
    onQueryChange: (String) -> Unit,
    onPrevHit: () -> Unit,
    onNextHit: () -> Unit,
    onJumpToHit: (SearchHit) -> Unit,
    onClose: () -> Unit
) {
    Surface(tonalElevation = 4.dp, color = MaterialTheme.colorScheme.surface) {
        Column(modifier = Modifier.fillMaxWidth().padding(10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                OutlinedTextField(
                    value = query,
                    onValueChange = onQueryChange,
                    placeholder = { Text("Find inside document...") },
                    singleLine = true,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.weight(1f).testTag("viewer_search_input")
                )
                if (hits.isNotEmpty()) {
                    IconButton(onClick = onPrevHit, modifier = Modifier.minimumInteractiveComponentSize().testTag("search_prev_hit")) {
                        Icon(Icons.Filled.KeyboardArrowUp, contentDescription = "Previous match")
                    }
                    IconButton(onClick = onNextHit, modifier = Modifier.minimumInteractiveComponentSize().testTag("search_next_hit")) {
                        Icon(Icons.Filled.KeyboardArrowDown, contentDescription = "Next match")
                    }
                }
                IconButton(onClick = onClose, modifier = Modifier.minimumInteractiveComponentSize()) {
                    Icon(Icons.Filled.Close, contentDescription = "Close search")
                }
            }
            if (query.isNotBlank()) {
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = if (hits.isEmpty()) "No matches found" else "Match ${activeHitIndex + 1} of ${hits.size} — tap to jump",
                    style = MaterialTheme.typography.labelSmall,
                    color = ElectricBlue
                )
                if (hits.isNotEmpty()) {
                    LazyColumn(
                        modifier = Modifier.heightIn(max = 150.dp),
                        contentPadding = PaddingValues(top = 4.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        items(hits.take(40)) { hit ->
                            Card(
                                modifier = Modifier.fillMaxWidth().clickable { onJumpToHit(hit) },
                                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)
                            ) {
                                Column(modifier = Modifier.padding(8.dp)) {
                                    Text(hit.sectionLabel, style = MaterialTheme.typography.labelSmall, color = ElectricBlue)
                                    Text(hit.snippet, style = MaterialTheme.typography.bodySmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
