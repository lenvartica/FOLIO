package com.example.ui.viewer

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.filled.Notes
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.FitScreen
import androidx.compose.material.icons.filled.GridView
import androidx.compose.material.icons.filled.RotateRight
import androidx.compose.material.icons.filled.TextSnippet
import androidx.compose.material.icons.filled.ZoomIn
import androidx.compose.material.icons.filled.ZoomOut
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ScrollableTabRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.MenuBook
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.OutlinedTextField
import com.example.data.local.AnnotationEntity
import com.example.data.local.PdfPageTheme
import com.example.data.local.PdfViewMode
import com.example.engine.DocumentContent
import com.example.engine.RichBlock
import com.example.engine.SpreadsheetCell
import com.example.engine.modules.SpreadsheetEngine
import com.example.ui.theme.ElectricBlue
import com.example.ui.theme.PureWhite
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

@Composable
fun PdfDocumentView(
    content: DocumentContent.PdfContent,
    documentId: String,
    currentPage: Int,
    continuousScroll: Boolean,
    defaultZoom: Float,
    pageTheme: PdfPageTheme = PdfPageTheme.WHITE,
    viewMode: PdfViewMode = if (continuousScroll) PdfViewMode.CONTINUOUS else PdfViewMode.SINGLE,
    autoScrollEnabled: Boolean = false,
    autoScrollSpeed: Float = 1.0f,
    annotations: List<AnnotationEntity> = emptyList(),
    isAnnotating: Boolean = false,
    activeAnnotationTool: AnnotationTool = AnnotationTool.HIGHLIGHT,
    activeAnnotationColorHex: String = "#FDE047",
    onPageThemeChange: (PdfPageTheme) -> Unit = {},
    onViewModeChange: (PdfViewMode) -> Unit = {},
    onToggleAutoScroll: () -> Unit = {},
    onRunAiOcr: () -> Unit = {},
    onAddAnnotation: (AnnotationEntity) -> Unit = {},
    onDeleteAnnotation: (Long) -> Unit = {},
    onPageChanged: (Int) -> Unit
) {
    var zoom by remember(defaultZoom) { mutableFloatStateOf(defaultZoom) }
    var rotation by remember { mutableIntStateOf(0) }
    var showThumbnails by remember { mutableStateOf(false) }
    var showSelectableTextDialog by remember { mutableStateOf(false) }
    var showGoToDialog by remember { mutableStateOf(false) }
    var showThemeMenu by remember { mutableStateOf(false) }
    var showModeMenu by remember { mutableStateOf(false) }
    var fitModeWidth by remember { mutableStateOf(true) }
    val listState = rememberLazyListState()
    val scope = rememberCoroutineScope()

    val pageColorFilter = remember(pageTheme) {
        when (pageTheme) {
            PdfPageTheme.WHITE -> null
            PdfPageTheme.SEPIA -> ColorFilter.colorMatrix(
                ColorMatrix(
                    floatArrayOf(
                        0.95f, 0f, 0f, 0f, 8f,
                        0f, 0.89f, 0f, 0f, 4f,
                        0f, 0f, 0.72f, 0f, -6f,
                        0f, 0f, 0f, 1f, 0f
                    )
                )
            )
            PdfPageTheme.DARK -> ColorFilter.colorMatrix(
                ColorMatrix(
                    floatArrayOf(
                        -0.9f, 0f, 0f, 0f, 232f,
                        0f, -0.9f, 0f, 0f, 236f,
                        0f, 0f, -0.88f, 0f, 240f,
                        0f, 0f, 0f, 1f, 0f
                    )
                )
            )
            PdfPageTheme.HIGH_CONTRAST -> ColorFilter.colorMatrix(
                ColorMatrix(
                    floatArrayOf(
                        1.45f, 0f, 0f, 0f, -55f,
                        0f, 1.45f, 0f, 0f, -55f,
                        0f, 0f, 1.45f, 0f, -55f,
                        0f, 0f, 0f, 1f, 0f
                    )
                )
            )
        }
    }

    val stageBg = when (pageTheme) {
        PdfPageTheme.WHITE -> MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f)
        PdfPageTheme.SEPIA -> Color(0xFFEBE0CC)
        PdfPageTheme.DARK -> Color(0xFF0F141E)
        PdfPageTheme.HIGH_CONTRAST -> Color.Black
    }

    LaunchedEffect(currentPage, viewMode) {
        if (viewMode == PdfViewMode.CONTINUOUS && currentPage in 0 until content.pageCount) {
            if (listState.firstVisibleItemIndex != currentPage) {
                listState.scrollToItem(currentPage)
            }
        }
    }

    // Gentle auto-scroll loop for hands-free reading
    LaunchedEffect(autoScrollEnabled, autoScrollSpeed, viewMode, content.pageCount) {
        if (autoScrollEnabled) {
            while (true) {
                val intervalMs = (5500L / autoScrollSpeed.coerceIn(0.5f, 3.0f)).toLong()
                delay(intervalMs)
                if (currentPage < content.pageCount - 1) {
                    val step = if (viewMode == PdfViewMode.SPREAD) 2 else 1
                    onPageChanged((currentPage + step).coerceAtMost(content.pageCount - 1))
                } else {
                    break
                }
            }
        }
    }

    Column(modifier = Modifier.fillMaxSize()) {
        // Format-specific PDF control bar
        Surface(
            tonalElevation = 2.dp,
            color = MaterialTheme.colorScheme.surface,
            modifier = Modifier.fillMaxWidth()
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 8.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                IconButton(onClick = { onPageChanged((currentPage - 1).coerceAtLeast(0)) }, enabled = currentPage > 0) {
                    Icon(Icons.AutoMirrored.Filled.KeyboardArrowLeft, contentDescription = "Previous page")
                }
                TextButton(onClick = { showGoToDialog = true }, modifier = Modifier.testTag("pdf_goto_page_btn")) {
                    Text("${currentPage + 1} / ${content.pageCount}", style = MaterialTheme.typography.labelLarge)
                }
                IconButton(onClick = { onPageChanged((currentPage + 1).coerceAtMost(content.pageCount - 1)) }, enabled = currentPage < content.pageCount - 1) {
                    Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = "Next page")
                }
                IconButton(onClick = { zoom = (zoom - 0.25f).coerceAtLeast(0.75f) }) {
                    Icon(Icons.Filled.ZoomOut, contentDescription = "Zoom out")
                }
                Text("${(zoom * 100).toInt()}%", style = MaterialTheme.typography.labelSmall)
                IconButton(onClick = { zoom = (zoom + 0.25f).coerceAtMost(3.0f) }) {
                    Icon(Icons.Filled.ZoomIn, contentDescription = "Zoom in")
                }
                IconButton(onClick = { rotation = (rotation + 90) % 360 }) {
                    Icon(Icons.Filled.RotateRight, contentDescription = "Rotate 90°")
                }
                IconButton(onClick = { fitModeWidth = !fitModeWidth; zoom = 1f }) {
                    Icon(Icons.Filled.FitScreen, contentDescription = if (fitModeWidth) "Fit page" else "Fit width")
                }
                Box {
                    IconButton(onClick = { showModeMenu = true }, modifier = Modifier.testTag("pdf_view_mode_btn")) {
                        Icon(Icons.Filled.MenuBook, contentDescription = "PDF reading mode")
                    }
                    DropdownMenu(expanded = showModeMenu, onDismissRequest = { showModeMenu = false }) {
                        PdfViewMode.entries.forEach { m ->
                            DropdownMenuItem(
                                text = { Text(if (m == viewMode) "✓ ${m.label}" else m.label) },
                                onClick = {
                                    onViewModeChange(m)
                                    showModeMenu = false
                                }
                            )
                        }
                    }
                }
                Box {
                    IconButton(onClick = { showThemeMenu = true }, modifier = Modifier.testTag("pdf_theme_btn")) {
                        Icon(Icons.Filled.Palette, contentDescription = "Page background theme")
                    }
                    DropdownMenu(expanded = showThemeMenu, onDismissRequest = { showThemeMenu = false }) {
                        PdfPageTheme.entries.forEach { t ->
                            DropdownMenuItem(
                                text = { Text(if (t == pageTheme) "✓ ${t.label}" else t.label) },
                                onClick = {
                                    onPageThemeChange(t)
                                    showThemeMenu = false
                                }
                            )
                        }
                    }
                }
                IconButton(onClick = onToggleAutoScroll, modifier = Modifier.testTag("pdf_autoscroll_btn")) {
                    Icon(
                        if (autoScrollEnabled) Icons.Filled.Stop else Icons.Filled.PlayArrow,
                        contentDescription = if (autoScrollEnabled) "Stop auto-scroll" else "Start auto-scroll",
                        tint = if (autoScrollEnabled) ElectricBlue else MaterialTheme.colorScheme.onSurface
                    )
                }
                IconButton(onClick = { showThumbnails = !showThumbnails }) {
                    Icon(Icons.Filled.GridView, contentDescription = "Toggle thumbnails")
                }
                IconButton(onClick = { showSelectableTextDialog = true }) {
                    Icon(Icons.Filled.TextSnippet, contentDescription = "Select page text")
                }
            }
        }

        if (content.isScannedLikely) {
            Surface(color = MaterialTheme.colorScheme.secondaryContainer, modifier = Modifier.fillMaxWidth()) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        "Scanned or image-based PDF detected.",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSecondaryContainer
                    )
                    TextButton(onClick = onRunAiOcr, modifier = Modifier.testTag("pdf_scanned_ocr_btn")) {
                        Icon(Icons.Filled.AutoAwesome, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Extract with AI OCR")
                    }
                }
            }
        }

        if (showThumbnails) {
            LazyRow(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(MaterialTheme.colorScheme.surfaceVariant)
                    .padding(vertical = 8.dp),
                contentPadding = PaddingValues(horizontal = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                items(content.pageCount) { pageIdx ->
                    PdfThumbnailItem(
                        pageIndex = pageIdx,
                        selected = pageIdx == currentPage,
                        renderPage = content.renderPage,
                        onClick = {
                            onPageChanged(pageIdx)
                            scope.launch {
                                if (viewMode == PdfViewMode.CONTINUOUS) listState.scrollToItem(pageIdx)
                            }
                        }
                    )
                }
            }
        }

        BoxWithConstraints(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .background(stageBg)
        ) {
            val density = LocalDensity.current
            val basePx = with(density) { maxWidth.toPx().toInt().coerceIn(480, 1440) }
            val renderWidthPx = (basePx * zoom).toInt().coerceIn(480, 2200)

            when (viewMode) {
                PdfViewMode.CONTINUOUS -> {
                    LazyColumn(
                        state = listState,
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(12.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        userScrollEnabled = !isAnnotating
                    ) {
                        items(content.pageCount) { idx ->
                            val pageAnns = remember(annotations, idx) { annotations.filter { it.pageIndex == idx } }
                            PdfPageCard(
                                documentId = documentId,
                                pageIndex = idx,
                                renderWidthPx = renderWidthPx,
                                rotation = rotation,
                                fitWidth = fitModeWidth,
                                zoom = zoom,
                                colorFilter = pageColorFilter,
                                annotations = pageAnns,
                                isAnnotating = isAnnotating && idx == currentPage,
                                activeAnnotationTool = activeAnnotationTool,
                                activeAnnotationColorHex = activeAnnotationColorHex,
                                renderPage = content.renderPage,
                                onAddAnnotation = onAddAnnotation,
                                onDeleteAnnotation = onDeleteAnnotation,
                                onVisible = { if (listState.firstVisibleItemIndex == idx) onPageChanged(idx) }
                            )
                        }
                    }
                }
                PdfViewMode.SPREAD -> {
                    val leftIdx = if (currentPage % 2 == 0) currentPage else currentPage - 1
                    val rightIdx = leftIdx + 1
                    Row(
                        modifier = Modifier
                            .fillMaxSize()
                            .verticalScroll(rememberScrollState())
                            .padding(10.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(modifier = Modifier.weight(1f)) {
                            PdfPageCard(
                                documentId = documentId,
                                pageIndex = leftIdx,
                                renderWidthPx = (renderWidthPx / 2).coerceAtLeast(360),
                                rotation = rotation,
                                fitWidth = true,
                                zoom = 1f,
                                colorFilter = pageColorFilter,
                                annotations = annotations.filter { it.pageIndex == leftIdx },
                                isAnnotating = isAnnotating,
                                activeAnnotationTool = activeAnnotationTool,
                                activeAnnotationColorHex = activeAnnotationColorHex,
                                renderPage = content.renderPage,
                                onAddAnnotation = onAddAnnotation,
                                onDeleteAnnotation = onDeleteAnnotation,
                                onVisible = {}
                            )
                        }
                        if (rightIdx < content.pageCount) {
                            Box(modifier = Modifier.weight(1f)) {
                                PdfPageCard(
                                    documentId = documentId,
                                    pageIndex = rightIdx,
                                    renderWidthPx = (renderWidthPx / 2).coerceAtLeast(360),
                                    rotation = rotation,
                                    fitWidth = true,
                                    zoom = 1f,
                                    colorFilter = pageColorFilter,
                                    annotations = annotations.filter { it.pageIndex == rightIdx },
                                    isAnnotating = false,
                                    activeAnnotationTool = activeAnnotationTool,
                                    activeAnnotationColorHex = activeAnnotationColorHex,
                                    renderPage = content.renderPage,
                                    onAddAnnotation = onAddAnnotation,
                                    onDeleteAnnotation = onDeleteAnnotation,
                                    onVisible = {}
                                )
                            }
                        }
                    }
                }
                PdfViewMode.SINGLE, PdfViewMode.BOOK -> {
                    val bgPad = if (viewMode == PdfViewMode.BOOK) 24.dp else 12.dp
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .then(
                                if (isAnnotating) Modifier
                                else Modifier
                                    .verticalScroll(rememberScrollState())
                                    .horizontalScroll(rememberScrollState())
                            )
                            .padding(bgPad),
                        contentAlignment = Alignment.Center
                    ) {
                        PdfPageCard(
                            documentId = documentId,
                            pageIndex = currentPage,
                            renderWidthPx = renderWidthPx,
                            rotation = rotation,
                            fitWidth = fitModeWidth,
                            zoom = zoom,
                            colorFilter = pageColorFilter,
                            annotations = annotations.filter { it.pageIndex == currentPage },
                            isAnnotating = isAnnotating,
                            activeAnnotationTool = activeAnnotationTool,
                            activeAnnotationColorHex = activeAnnotationColorHex,
                            renderPage = content.renderPage,
                            onAddAnnotation = onAddAnnotation,
                            onDeleteAnnotation = onDeleteAnnotation,
                            onVisible = {}
                        )
                    }
                }
            }
        }
    }

    if (showGoToDialog) {
        var pageInput by remember { mutableStateOf("${currentPage + 1}") }
        AlertDialog(
            onDismissRequest = { showGoToDialog = false },
            title = { Text("Go to Page") },
            text = {
                OutlinedTextField(
                    value = pageInput,
                    onValueChange = { pageInput = it.filter(Char::isDigit) },
                    label = { Text("Page (1–${content.pageCount})") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("pdf_goto_input")
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        val target = (pageInput.toIntOrNull() ?: 1) - 1
                        onPageChanged(target.coerceIn(0, content.pageCount - 1))
                        showGoToDialog = false
                    },
                    modifier = Modifier.testTag("pdf_goto_confirm_btn")
                ) { Text("Go") }
            },
            dismissButton = {
                TextButton(onClick = { showGoToDialog = false }) { Text("Cancel") }
            }
        )
    }

    if (showSelectableTextDialog) {
        val pageTxt = content.pageTexts.getOrElse(currentPage) { "" }
            .ifBlank { "No embedded text layer found on Page ${currentPage + 1} (this may be a scanned/image PDF). Try AI OCR to extract text." }
        AlertDialog(
            onDismissRequest = { showSelectableTextDialog = false },
            title = { Text("Page ${currentPage + 1} Text") },
            text = {
                SelectionContainer {
                    Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
                        Text(pageTxt, style = MaterialTheme.typography.bodyMedium)
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showSelectableTextDialog = false }) { Text("Close") }
            }
        )
    }
}

@Composable
private fun PdfPageCard(
    documentId: String,
    pageIndex: Int,
    renderWidthPx: Int,
    rotation: Int,
    fitWidth: Boolean,
    zoom: Float,
    colorFilter: ColorFilter?,
    annotations: List<AnnotationEntity>,
    isAnnotating: Boolean,
    activeAnnotationTool: AnnotationTool,
    activeAnnotationColorHex: String,
    renderPage: suspend (Int, Int, Int) -> Bitmap?,
    onAddAnnotation: (AnnotationEntity) -> Unit,
    onDeleteAnnotation: (Long) -> Unit,
    onVisible: () -> Unit
) {
    var bitmap by remember(pageIndex, renderWidthPx, rotation) { mutableStateOf<Bitmap?>(null) }
    LaunchedEffect(pageIndex, renderWidthPx, rotation) {
        onVisible()
        bitmap = renderPage(pageIndex, renderWidthPx, rotation)
    }

    Card(
        shape = RoundedCornerShape(8.dp),
        colors = CardDefaults.cardColors(containerColor = PureWhite),
        elevation = CardDefaults.cardElevation(defaultElevation = 3.dp),
        modifier = if (fitWidth && zoom <= 1.05f) Modifier.fillMaxWidth() else Modifier
    ) {
        val bmp = bitmap
        if (bmp == null) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(380.dp),
                contentAlignment = Alignment.Center
            ) {
                CircularProgressIndicator(modifier = Modifier.size(28.dp))
            }
        } else {
            val ratio = (bmp.width.toFloat() / bmp.height.coerceAtLeast(1).toFloat()).coerceIn(0.4f, 2.5f)
            Box(
                modifier = (if (fitWidth && zoom <= 1.05f) Modifier.fillMaxWidth() else Modifier.width((bmp.width / 2).dp))
                    .aspectRatio(ratio)
            ) {
                Image(
                    bitmap = bmp.asImageBitmap(),
                    contentDescription = "PDF Page ${pageIndex + 1}",
                    contentScale = ContentScale.FillBounds,
                    colorFilter = colorFilter,
                    modifier = Modifier.fillMaxSize()
                )
                if (annotations.isNotEmpty() || isAnnotating) {
                    PageAnnotationOverlay(
                        documentId = documentId,
                        pageIndex = pageIndex,
                        annotations = annotations,
                        isEditMode = isAnnotating,
                        activeTool = activeAnnotationTool,
                        activeColorHex = activeAnnotationColorHex,
                        onAddAnnotation = onAddAnnotation,
                        onDeleteAnnotation = onDeleteAnnotation,
                        modifier = Modifier.fillMaxSize()
                    )
                }
            }
        }
    }
}

@Composable
private fun PdfThumbnailItem(
    pageIndex: Int,
    selected: Boolean,
    renderPage: suspend (Int, Int, Int) -> Bitmap?,
    onClick: () -> Unit
) {
    var thumb by remember(pageIndex) { mutableStateOf<Bitmap?>(null) }
    LaunchedEffect(pageIndex) {
        thumb = renderPage(pageIndex, 180, 0)
    }
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier
            .clip(RoundedCornerShape(8.dp))
            .border(
                width = if (selected) 2.dp else 1.dp,
                color = if (selected) ElectricBlue else MaterialTheme.colorScheme.outline,
                shape = RoundedCornerShape(8.dp)
            )
            .clickable(onClick = onClick)
            .padding(4.dp)
    ) {
        val bmp = thumb
        if (bmp != null) {
            Image(
                bitmap = bmp.asImageBitmap(),
                contentDescription = "Thumbnail ${pageIndex + 1}",
                modifier = Modifier.size(width = 58.dp, height = 78.dp),
                contentScale = ContentScale.Crop
            )
        } else {
            Box(modifier = Modifier.size(width = 58.dp, height = 78.dp), contentAlignment = Alignment.Center) {
                Text("${pageIndex + 1}", style = MaterialTheme.typography.labelSmall)
            }
        }
        Text("${pageIndex + 1}", style = MaterialTheme.typography.labelSmall, color = if (selected) ElectricBlue else MaterialTheme.colorScheme.onSurface)
    }
}

@Composable
fun RichDocumentView(
    content: DocumentContent.RichDocumentContent,
    currentSection: Int,
    defaultZoom: Float,
    onSectionChanged: (Int) -> Unit
) {
    var fontScale by remember(defaultZoom) { mutableFloatStateOf(defaultZoom.coerceIn(0.8f, 2.0f)) }
    val listState = rememberLazyListState()

    LaunchedEffect(currentSection) {
        if (currentSection in content.blocks.indices) {
            listState.scrollToItem(currentSection)
        }
    }

    Column(modifier = Modifier.fillMaxSize()) {
        Surface(tonalElevation = 2.dp, color = MaterialTheme.colorScheme.surface) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = "${content.blocks.size} content blocks",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = { fontScale = (fontScale - 0.15f).coerceAtLeast(0.8f) }) {
                        Icon(Icons.Filled.ZoomOut, contentDescription = "Decrease size")
                    }
                    Text("${(fontScale * 100).toInt()}%", style = MaterialTheme.typography.labelSmall)
                    IconButton(onClick = { fontScale = (fontScale + 0.15f).coerceAtMost(2.0f) }) {
                        Icon(Icons.Filled.ZoomIn, contentDescription = "Increase size")
                    }
                }
            }
        }

        SelectionContainer(modifier = Modifier.weight(1f).fillMaxWidth()) {
            LazyColumn(
                state = listState,
                modifier = Modifier
                    .fillMaxSize()
                    .widthIn(max = 820.dp)
                    .align(Alignment.CenterHorizontally),
                contentPadding = PaddingValues(18.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                if (content.headers.isNotEmpty()) {
                    item {
                        Text(
                            text = content.headers.joinToString(" • "),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        HorizontalDivider(modifier = Modifier.padding(top = 6.dp))
                    }
                }

                itemsIndexed(content.blocks) { idx, block ->
                    RenderRichBlock(
                        block = block,
                        fontScale = fontScale,
                        mediaImages = content.mediaImages
                    )
                }

                if (content.footers.isNotEmpty()) {
                    item {
                        HorizontalDivider(modifier = Modifier.padding(bottom = 6.dp))
                        Text(
                            text = content.footers.joinToString(" • "),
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
fun RenderRichBlock(
    block: RichBlock,
    fontScale: Float,
    mediaImages: Map<String, ByteArray>,
    textColor: Color = MaterialTheme.colorScheme.onBackground
) {
    when (block) {
        is RichBlock.Heading -> {
            val baseSp = when (block.level) {
                1 -> 24f
                2 -> 20f
                3 -> 17.5f
                else -> 16f
            }
            Text(
                text = block.text,
                fontSize = (baseSp * fontScale).sp,
                lineHeight = (baseSp * 1.3f * fontScale).sp,
                fontWeight = FontWeight.Bold,
                color = textColor,
                modifier = Modifier.padding(top = 6.dp)
            )
        }
        is RichBlock.Paragraph -> {
            val baseModifier = if (block.isQuote) {
                Modifier
                    .fillMaxWidth()
                    .border(2.dp, ElectricBlue.copy(alpha = 0.5f), RoundedCornerShape(8.dp))
                    .background(ElectricBlue.copy(alpha = 0.06f), RoundedCornerShape(8.dp))
                    .padding(12.dp)
            } else Modifier.fillMaxWidth()

            Text(
                text = block.text,
                fontSize = (15.5f * fontScale).sp,
                lineHeight = (23f * fontScale).sp,
                color = textColor,
                modifier = baseModifier
            )
        }
        is RichBlock.BulletList -> {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                block.items.forEachIndexed { idx, item ->
                    Row(modifier = Modifier.fillMaxWidth()) {
                        Text(
                            text = if (block.ordered) "${idx + 1}." else "•",
                            fontSize = (15f * fontScale).sp,
                            fontWeight = FontWeight.Bold,
                            color = ElectricBlue,
                            modifier = Modifier.width(22.dp)
                        )
                        Text(
                            text = item,
                            fontSize = (15f * fontScale).sp,
                            lineHeight = (22f * fontScale).sp,
                            color = textColor,
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
            }
        }
        is RichBlock.TableBlock -> {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .border(1.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(8.dp))
            ) {
                Column {
                    block.rows.forEachIndexed { rIdx, row ->
                        Row(
                            modifier = Modifier.background(
                                if (rIdx == 0 && block.hasHeaderRow) MaterialTheme.colorScheme.surfaceVariant else Color.Transparent
                            )
                        ) {
                            row.forEach { cell ->
                                Text(
                                    text = cell,
                                    fontSize = (13.5f * fontScale).sp,
                                    fontWeight = if (rIdx == 0 && block.hasHeaderRow) FontWeight.SemiBold else FontWeight.Normal,
                                    color = textColor,
                                    modifier = Modifier
                                        .widthIn(min = 90.dp, max = 220.dp)
                                        .border(0.5.dp, MaterialTheme.colorScheme.outline)
                                        .padding(8.dp)
                                )
                            }
                        }
                    }
                }
            }
        }
        is RichBlock.CodeBlock -> {
            Surface(
                color = MaterialTheme.colorScheme.surfaceVariant,
                shape = RoundedCornerShape(10.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
            ) {
                Text(
                    text = block.code,
                    fontFamily = FontFamily.Monospace,
                    fontSize = (13f * fontScale).sp,
                    lineHeight = (19f * fontScale).sp,
                    modifier = Modifier.padding(12.dp)
                )
            }
        }
        is RichBlock.ImageBlock -> {
            val bytes = mediaImages[block.mediaKey]
                ?: mediaImages.entries.firstOrNull { it.key.endsWith(block.mediaKey.substringAfterLast('/')) }?.value
            val bmp = remember(bytes) {
                bytes?.let { BitmapFactory.decodeByteArray(it, 0, it.size) }
            }
            if (bmp != null) {
                Image(
                    bitmap = bmp.asImageBitmap(),
                    contentDescription = block.caption.ifBlank { "Embedded document image" },
                    contentScale = ContentScale.FillWidth,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(10.dp))
                )
            }
        }
        is RichBlock.HyperlinkBlock -> {
            Text(
                text = "${block.label}: ${block.url}",
                color = ElectricBlue,
                fontSize = (14f * fontScale).sp
            )
        }
        RichBlock.Divider -> HorizontalDivider()
    }
}

@Composable
fun SpreadsheetView(
    content: DocumentContent.SpreadsheetContent,
    activeSheetIndex: Int,
    onSheetChanged: (Int) -> Unit,
    onExportCsv: (String, String) -> Unit
) {
    val safeSheetIdx = activeSheetIndex.coerceIn(0, (content.sheets.size - 1).coerceAtLeast(0))
    val sheet = content.sheets.getOrNull(safeSheetIdx) ?: return
    var selectedCell by remember(safeSheetIdx) { mutableStateOf<SpreadsheetCell?>(null) }
    var zoom by remember { mutableFloatStateOf(1.0f) }
    val hScroll = rememberScrollState()

    Column(modifier = Modifier.fillMaxSize()) {
        if (content.sheets.size > 1) {
            ScrollableTabRow(selectedTabIndex = safeSheetIdx, edgePadding = 8.dp) {
                content.sheets.forEachIndexed { idx, s ->
                    Tab(
                        selected = idx == safeSheetIdx,
                        onClick = { onSheetChanged(idx) },
                        text = { Text(s.name, maxLines = 1, overflow = TextOverflow.Ellipsis) }
                    )
                }
            }
        }

        // Toolbar + Formula Bar
        Surface(tonalElevation = 2.dp, color = MaterialTheme.colorScheme.surface) {
            Column(modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = "${sheet.name} (${sheet.rowCount}×${sheet.colCount})",
                        style = MaterialTheme.typography.labelLarge
                    )
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        IconButton(onClick = { zoom = (zoom - 0.15f).coerceAtLeast(0.75f) }) {
                            Icon(Icons.Filled.ZoomOut, contentDescription = "Zoom out")
                        }
                        IconButton(onClick = { zoom = (zoom + 0.15f).coerceAtMost(1.8f) }) {
                            Icon(Icons.Filled.ZoomIn, contentDescription = "Zoom in")
                        }
                        IconButton(onClick = {
                            val csv = sheet.rows.joinToString("\n") { row ->
                                row.joinToString(",") { cell ->
                                    val escaped = cell.displayValue.replace("\"", "\"\"")
                                    "\"$escaped\""
                                }
                            }
                            onExportCsv("${sheet.name}.csv", csv)
                        }) {
                            Icon(Icons.Filled.Download, contentDescription = "Export worksheet CSV")
                        }
                    }
                }
                val cell = selectedCell
                if (cell != null) {
                    val ref = "${SpreadsheetEngine.colIndexToLetter(cell.col)}${cell.row + 1}"
                    val formulaInfo = cell.formula?.let { "  |  Formula: $it" }.orEmpty()
                    Text(
                        text = "$ref: ${cell.displayValue}$formulaInfo",
                        style = MaterialTheme.typography.labelSmall,
                        color = ElectricBlue,
                        maxLines = 2
                    )
                }
                if (content.notes.isNotEmpty()) {
                    Text(
                        text = content.notes.joinToString(" "),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }

        val cellWidth = (118 * zoom).dp
        val rowNumWidth = (46 * zoom).dp

        // Column header row
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(MaterialTheme.colorScheme.surfaceVariant)
                .horizontalScroll(hScroll)
        ) {
            Box(
                modifier = Modifier
                    .width(rowNumWidth)
                    .height(34.dp)
                    .border(0.5.dp, MaterialTheme.colorScheme.outline),
                contentAlignment = Alignment.Center
            ) {
                Text("#", style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold)
            }
            for (c in 0 until sheet.colCount) {
                Box(
                    modifier = Modifier
                        .width(cellWidth)
                        .height(34.dp)
                        .border(0.5.dp, MaterialTheme.colorScheme.outline),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = SpreadsheetEngine.colIndexToLetter(c),
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        }

        // Virtualized rows
        LazyColumn(modifier = Modifier.weight(1f).fillMaxWidth()) {
            itemsIndexed(sheet.rows) { rIdx, row ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(hScroll)
                        .background(
                            if (rIdx == 0 && sheet.frozenRows > 0) ElectricBlue.copy(alpha = 0.08f)
                            else if (rIdx % 2 == 1) MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.28f)
                            else MaterialTheme.colorScheme.surface
                        )
                ) {
                    Box(
                        modifier = Modifier
                            .width(rowNumWidth)
                            .height(36.dp)
                            .border(0.5.dp, MaterialTheme.colorScheme.outline),
                        contentAlignment = Alignment.Center
                    ) {
                        Text("${rIdx + 1}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    row.forEach { cell ->
                        if (cell.isCoveredByMerge) return@forEach
                        val isSel = selectedCell?.row == cell.row && selectedCell?.col == cell.col
                        val spanWidth = cellWidth * cell.colSpan.coerceAtLeast(1)
                        val bgTint = cell.backgroundColorHex?.let { hex ->
                            runCatching { Color(android.graphics.Color.parseColor(hex)) }.getOrNull()?.copy(alpha = 0.25f)
                        } ?: Color.Transparent
                        Box(
                            modifier = Modifier
                                .width(spanWidth)
                                .height(36.dp)
                                .background(bgTint)
                                .border(if (isSel) 1.5.dp else 0.5.dp, if (isSel) ElectricBlue else MaterialTheme.colorScheme.outline)
                                .clickable { selectedCell = cell }
                                .padding(horizontal = 6.dp),
                            contentAlignment = if (cell.isNumeric) Alignment.CenterEnd else Alignment.CenterStart
                        ) {
                            Text(
                                text = cell.displayValue,
                                fontSize = (12.5f * zoom).sp,
                                fontWeight = if (cell.isHeader || cell.isBold) FontWeight.SemiBold else FontWeight.Normal,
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
fun PresentationView(
    content: DocumentContent.PresentationContent,
    currentSlideIndex: Int,
    onSlideChanged: (Int) -> Unit
) {
    val safeIdx = currentSlideIndex.coerceIn(0, (content.slides.size - 1).coerceAtLeast(0))
    val slide = content.slides.getOrNull(safeIdx) ?: return
    var showNotes by remember { mutableStateOf(false) }
    var zoom by remember { mutableFloatStateOf(1f) }
    val aspectRatio = (content.slideWidthPt / content.slideHeightPt).coerceIn(1.1f, 2.0f)

    Column(modifier = Modifier.fillMaxSize()) {
        Surface(tonalElevation = 2.dp, color = MaterialTheme.colorScheme.surface) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = { onSlideChanged((safeIdx - 1).coerceAtLeast(0)) }, enabled = safeIdx > 0) {
                        Icon(Icons.AutoMirrored.Filled.KeyboardArrowLeft, contentDescription = "Previous slide")
                    }
                    Text("Slide ${safeIdx + 1} / ${content.slides.size}", style = MaterialTheme.typography.labelLarge)
                    IconButton(onClick = { onSlideChanged((safeIdx + 1).coerceAtMost(content.slides.size - 1)) }, enabled = safeIdx < content.slides.size - 1) {
                        Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = "Next slide")
                    }
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = { zoom = (zoom - 0.2f).coerceAtLeast(1f) }) {
                        Icon(Icons.Filled.ZoomOut, contentDescription = "Zoom out")
                    }
                    IconButton(onClick = { zoom = (zoom + 0.2f).coerceAtMost(2.5f) }) {
                        Icon(Icons.Filled.ZoomIn, contentDescription = "Zoom in")
                    }
                    if (slide.notes.isNotBlank()) {
                        IconButton(onClick = { showNotes = !showNotes }) {
                            Icon(Icons.AutoMirrored.Filled.Notes, contentDescription = "Speaker notes")
                        }
                    }
                }
            }
        }

        // Slide Stage
        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .background(Color(0xFF0F172A))
                .padding(14.dp),
            contentAlignment = Alignment.Center
        ) {
            val bgColor = remember(slide.backgroundHex) {
                slide.backgroundHex?.let { hex ->
                    runCatching { Color(android.graphics.Color.parseColor("#$hex")) }.getOrNull()
                } ?: PureWhite
            }
            val isDarkBg = (bgColor.red * 0.299f + bgColor.green * 0.587f + bgColor.blue * 0.114f) < 0.5f

            Card(
                shape = RoundedCornerShape(12.dp),
                colors = CardDefaults.cardColors(containerColor = bgColor),
                elevation = CardDefaults.cardElevation(defaultElevation = 6.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(aspectRatio)
                    .graphicsLayer(scaleX = zoom, scaleY = zoom)
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .verticalScroll(rememberScrollState())
                        .padding(18.dp)
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        slide.elements.forEach { el ->
                            if (el.imageBytes != null) {
                                val bmp = remember(el.imageBytes) {
                                    BitmapFactory.decodeByteArray(el.imageBytes, 0, el.imageBytes.size)
                                }
                                if (bmp != null) {
                                    Image(
                                        bitmap = bmp.asImageBitmap(),
                                        contentDescription = "Slide graphic",
                                        contentScale = ContentScale.Fit,
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .height(140.dp)
                                    )
                                }
                            } else if (el.tableRows.isNotEmpty()) {
                                RenderRichBlock(
                                    block = RichBlock.TableBlock(el.tableRows, hasHeaderRow = true),
                                    fontScale = 0.78f,
                                    mediaImages = emptyMap(),
                                    textColor = if (isDarkBg) PureWhite else Color(0xFF0F172A)
                                )
                            } else if (el.text.isNotBlank()) {
                                val elColor = el.textColorHex?.let { hex ->
                                    runCatching { Color(android.graphics.Color.parseColor(hex)) }.getOrNull()
                                } ?: if (isDarkBg) PureWhite else Color(0xFF0F172A)
                                SelectionContainer {
                                    Text(
                                        text = el.text,
                                        style = if (el.isTitle) MaterialTheme.typography.titleLarge else MaterialTheme.typography.bodyMedium,
                                        fontWeight = if (el.isTitle) FontWeight.Bold else FontWeight.Normal,
                                        color = elColor
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        if (showNotes && slide.notes.isNotBlank()) {
            Surface(color = MaterialTheme.colorScheme.surface, tonalElevation = 4.dp) {
                Column(modifier = Modifier.fillMaxWidth().padding(12.dp)) {
                    Text("Speaker Notes", style = MaterialTheme.typography.labelMedium, color = ElectricBlue)
                    Text(slide.notes, style = MaterialTheme.typography.bodySmall)
                }
            }
        }

        // Slide thumbnail strip
        LazyRow(
            modifier = Modifier
                .fillMaxWidth()
                .background(MaterialTheme.colorScheme.surface)
                .padding(vertical = 8.dp),
            contentPadding = PaddingValues(horizontal = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            itemsIndexed(content.slides) { idx, s ->
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = if (idx == safeIdx) ElectricBlue.copy(alpha = 0.14f) else MaterialTheme.colorScheme.surfaceVariant,
                    modifier = Modifier
                        .width(120.dp)
                        .border(
                            width = if (idx == safeIdx) 2.dp else 1.dp,
                            color = if (idx == safeIdx) ElectricBlue else MaterialTheme.colorScheme.outline,
                            shape = RoundedCornerShape(8.dp)
                        )
                        .clickable { onSlideChanged(idx) }
                        .padding(8.dp)
                ) {
                    Column {
                        Text("${idx + 1}", style = MaterialTheme.typography.labelSmall, color = ElectricBlue, fontWeight = FontWeight.Bold)
                        Text(s.title, style = MaterialTheme.typography.bodySmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
        }
    }
}
