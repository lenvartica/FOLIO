package com.example.ui.viewer

import android.graphics.BitmapFactory
import android.os.Build
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Code
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.FitScreen
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.InsertDriveFile
import androidx.compose.material.icons.filled.RotateRight
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.WrapText
import androidx.compose.material.icons.filled.ZoomIn
import androidx.compose.material.icons.filled.ZoomOut
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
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
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.ImageLoader
import coil.compose.AsyncImage
import coil.decode.GifDecoder
import coil.decode.ImageDecoderDecoder
import coil.decode.SvgDecoder
import coil.request.ImageRequest
import com.example.data.local.EpubReaderTheme
import com.example.data.local.UserSettings
import com.example.engine.ArchiveEntryItem
import com.example.engine.DocumentContent
import com.example.ui.formatByteSize
import com.example.ui.theme.DeepGraphite
import com.example.ui.theme.ElectricBlue
import com.example.ui.theme.GraphiteInk
import com.example.ui.theme.JetBrainsMono
import com.example.ui.theme.LexendFont
import com.example.ui.theme.PureWhite
import com.example.ui.theme.SepiaBackground
import com.example.ui.theme.SepiaInk
import com.example.ui.theme.SheetGreen
import kotlinx.coroutines.launch

@Composable
fun EbookView(
    content: DocumentContent.EbookContent,
    currentChapter: Int,
    settings: UserSettings,
    onChapterChanged: (Int) -> Unit,
    onFontSizeChange: (Float) -> Unit,
    onThemeChange: (EpubReaderTheme) -> Unit
) {
    if (content.isComicPages) {
        val total = content.comicPages.size.coerceAtLeast(1)
        val safeIdx = currentChapter.coerceIn(0, total - 1)
        var zoom by remember { mutableFloatStateOf(1f) }
        Column(modifier = Modifier.fillMaxSize().background(Color.Black)) {
            Surface(color = DeepGraphite) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        IconButton(onClick = { onChapterChanged((safeIdx - 1).coerceAtLeast(0)) }, enabled = safeIdx > 0) {
                            Icon(Icons.AutoMirrored.Filled.KeyboardArrowLeft, contentDescription = "Previous page", tint = PureWhite)
                        }
                        Text("Page ${safeIdx + 1} / $total", color = PureWhite, style = MaterialTheme.typography.labelLarge)
                        IconButton(onClick = { onChapterChanged((safeIdx + 1).coerceAtMost(total - 1)) }, enabled = safeIdx < total - 1) {
                            Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = "Next page", tint = PureWhite)
                        }
                    }
                    Row {
                        IconButton(onClick = { zoom = (zoom - 0.25f).coerceAtLeast(1f) }) {
                            Icon(Icons.Filled.ZoomOut, contentDescription = "Zoom out", tint = PureWhite)
                        }
                        IconButton(onClick = { zoom = (zoom + 0.25f).coerceAtMost(3f) }) {
                            Icon(Icons.Filled.ZoomIn, contentDescription = "Zoom in", tint = PureWhite)
                        }
                    }
                }
            }
            val bytes = content.comicPages.getOrNull(safeIdx)
            val bmp = remember(bytes) { bytes?.let { BitmapFactory.decodeByteArray(it, 0, it.size) } }
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .horizontalScroll(rememberScrollState()),
                contentAlignment = Alignment.Center
            ) {
                if (bmp != null) {
                    Image(
                        bitmap = bmp.asImageBitmap(),
                        contentDescription = "Comic page ${safeIdx + 1}",
                        contentScale = ContentScale.Fit,
                        modifier = Modifier
                            .fillMaxWidth()
                            .graphicsLayer(scaleX = zoom, scaleY = zoom)
                    )
                }
            }
        }
        return
    }

    val totalChapters = content.chapters.size.coerceAtLeast(1)
    val safeChap = currentChapter.coerceIn(0, totalChapters - 1)
    val chapter = content.chapters.getOrNull(safeChap) ?: return

    val (bgColor, inkColor) = when (settings.epubReaderTheme) {
        EpubReaderTheme.LIGHT -> PureWhite to GraphiteInk
        EpubReaderTheme.SEPIA -> SepiaBackground to SepiaInk
        EpubReaderTheme.DARK -> DeepGraphite to Color(0xFFE2E8F0)
    }

    Column(modifier = Modifier.fillMaxSize().background(bgColor)) {
        // E-book Reader Controls
        Surface(tonalElevation = 2.dp, color = MaterialTheme.colorScheme.surface) {
            Column(modifier = Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 6.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        IconButton(onClick = { onChapterChanged((safeChap - 1).coerceAtLeast(0)) }, enabled = safeChap > 0) {
                            Icon(Icons.AutoMirrored.Filled.KeyboardArrowLeft, contentDescription = "Previous chapter")
                        }
                        Text(
                            text = "Ch ${safeChap + 1}/$totalChapters",
                            style = MaterialTheme.typography.labelLarge
                        )
                        IconButton(onClick = { onChapterChanged((safeChap + 1).coerceAtMost(totalChapters - 1)) }, enabled = safeChap < totalChapters - 1) {
                            Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = "Next chapter")
                        }
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        TextButton(onClick = { onFontSizeChange((settings.epubFontSizeSp - 2f).coerceAtLeast(12f)) }) {
                            Text("A-")
                        }
                        TextButton(onClick = { onFontSizeChange((settings.epubFontSizeSp + 2f).coerceAtMost(28f)) }) {
                            Text("A+")
                        }
                    }
                }
                SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                    EpubReaderTheme.entries.forEachIndexed { idx, th ->
                        SegmentedButton(
                            selected = settings.epubReaderTheme == th,
                            onClick = { onThemeChange(th) },
                            shape = SegmentedButtonDefaults.itemShape(idx, EpubReaderTheme.entries.size)
                        ) {
                            Text(th.label, maxLines = 1)
                        }
                    }
                }
            }
        }

        SelectionContainer(modifier = Modifier.weight(1f).fillMaxWidth()) {
            LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .widthIn(max = 760.dp)
                    .align(Alignment.CenterHorizontally),
                contentPadding = PaddingValues(settings.readerMarginDp.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                if (safeChap == 0 && content.coverImageBytes != null) {
                    item {
                        val coverBmp = remember(content.coverImageBytes) {
                            BitmapFactory.decodeByteArray(content.coverImageBytes, 0, content.coverImageBytes.size)
                        }
                        if (coverBmp != null) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Image(
                                    bitmap = coverBmp.asImageBitmap(),
                                    contentDescription = "Book Cover",
                                    modifier = Modifier.size(width = 88.dp, height = 126.dp).clip(RoundedCornerShape(8.dp)),
                                    contentScale = ContentScale.Crop
                                )
                                Spacer(modifier = Modifier.width(14.dp))
                                Column {
                                    Text(content.title, style = MaterialTheme.typography.titleLarge, color = inkColor, fontWeight = FontWeight.Bold)
                                    content.author?.let {
                                        Text("by $it", style = MaterialTheme.typography.bodyMedium, color = inkColor.copy(alpha = 0.75f))
                                    }
                                }
                            }
                            HorizontalDivider(modifier = Modifier.padding(top = 10.dp))
                        }
                    }
                }

                item {
                    Text(
                        text = chapter.title,
                        fontFamily = if (settings.dyslexiaFont) LexendFont else androidx.compose.ui.text.font.FontFamily.Default,
                        fontSize = (settings.epubFontSizeSp + 5f).sp,
                        lineHeight = ((settings.epubFontSizeSp + 5f) * settings.epubLineHeightMultiplier * 0.85f).sp,
                        fontWeight = FontWeight.Bold,
                        color = inkColor
                    )
                }

                items(chapter.blocks) { block ->
                    val fontScale = settings.epubFontSizeSp / 16f
                    RenderRichBlock(
                        block = block,
                        fontScale = fontScale,
                        mediaImages = content.mediaImages,
                        textColor = inkColor
                    )
                }
            }
        }
    }
}

@Composable
fun TextCodeView(
    content: DocumentContent.TextCodeContent,
    settings: UserSettings,
    onToggleLineWrap: (Boolean) -> Unit
) {
    var previewMarkdown by remember(content.isMarkdown) { mutableStateOf(content.isMarkdown) }
    var fontSizeSp by remember { mutableFloatStateOf(14f) }

    Column(modifier = Modifier.fillMaxSize()) {
        Surface(tonalElevation = 2.dp, color = MaterialTheme.colorScheme.surface) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    AssistChip(onClick = {}, label = { Text(content.languageLabel) })
                    if (content.isMarkdown) {
                        IconButton(onClick = { previewMarkdown = !previewMarkdown }) {
                            Icon(
                                imageVector = if (previewMarkdown) Icons.Filled.Code else Icons.Filled.Visibility,
                                contentDescription = if (previewMarkdown) "View raw markdown" else "Preview rendered markdown"
                            )
                        }
                    }
                    IconButton(onClick = { onToggleLineWrap(!settings.lineWrapText) }) {
                        Icon(
                            imageVector = Icons.Filled.WrapText,
                            contentDescription = "Toggle line wrap",
                            tint = if (settings.lineWrapText) ElectricBlue else MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = { fontSizeSp = (fontSizeSp - 1.5f).coerceAtLeast(10f) }) {
                        Icon(Icons.Filled.ZoomOut, contentDescription = "Decrease font")
                    }
                    IconButton(onClick = { fontSizeSp = (fontSizeSp + 1.5f).coerceAtMost(24f) }) {
                        Icon(Icons.Filled.ZoomIn, contentDescription = "Increase font")
                    }
                }
            }
        }

        if (content.isMarkdown && previewMarkdown) {
            SelectionContainer(modifier = Modifier.weight(1f).fillMaxWidth()) {
                LazyColumn(
                    modifier = Modifier
                        .fillMaxSize()
                        .widthIn(max = 820.dp)
                        .align(Alignment.CenterHorizontally),
                    contentPadding = PaddingValues(18.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    items(content.markdownBlocks) { block ->
                        RenderRichBlock(
                            block = block,
                            fontScale = fontSizeSp / 14f,
                            mediaImages = emptyMap()
                        )
                    }
                }
            }
        } else {
            val horizModifier = if (settings.lineWrapText) Modifier else Modifier.horizontalScroll(rememberScrollState())
            SelectionContainer(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .then(horizModifier)
            ) {
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(12.dp)
                ) {
                    if (settings.showLineNumbers) {
                        val visibleLines = content.lines.take(4000)
                        itemsIndexed(visibleLines) { idx, line ->
                            val styled = content.highlightedLines.getOrNull(idx)
                            Row(modifier = Modifier.fillMaxWidth()) {
                                Text(
                                    text = "${idx + 1}".padStart(4, ' '),
                                    fontFamily = JetBrainsMono,
                                    fontSize = fontSizeSp.sp,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f),
                                    modifier = Modifier.padding(end = 10.dp)
                                )
                                if (styled != null) {
                                    Text(
                                        text = styled,
                                        fontFamily = JetBrainsMono,
                                        fontSize = fontSizeSp.sp,
                                        lineHeight = (fontSizeSp * settings.epubLineHeightMultiplier).sp
                                    )
                                } else {
                                    Text(
                                        text = line,
                                        fontFamily = JetBrainsMono,
                                        fontSize = fontSizeSp.sp,
                                        lineHeight = (fontSizeSp * settings.epubLineHeightMultiplier).sp
                                    )
                                }
                            }
                        }
                    } else {
                        item {
                            Text(
                                text = content.highlightedText,
                                fontFamily = JetBrainsMono,
                                fontSize = fontSizeSp.sp,
                                lineHeight = (fontSizeSp * 1.45f).sp
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun ImageView(
    content: DocumentContent.ImageContent,
    currentPage: Int,
    onPageChanged: (Int) -> Unit
) {
    val context = LocalContext.current
    val totalPages = content.pages.size.coerceAtLeast(1)
    val safeIdx = currentPage.coerceIn(0, totalPages - 1)
    var scale by remember { mutableFloatStateOf(1f) }
    var offsetX by remember { mutableFloatStateOf(0f) }
    var offsetY by remember { mutableFloatStateOf(0f) }
    var rotation by remember { mutableFloatStateOf(0f) }

    val imageLoader = remember(context) {
        ImageLoader.Builder(context)
            .components {
                add(SvgDecoder.Factory())
                if (Build.VERSION.SDK_INT >= 28) {
                    add(ImageDecoderDecoder.Factory())
                } else {
                    add(GifDecoder.Factory())
                }
            }
            .build()
    }

    Column(modifier = Modifier.fillMaxSize().background(Color(0xFF101113))) {
        Surface(color = DeepGraphite) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (totalPages > 1) {
                        IconButton(onClick = { onPageChanged((safeIdx - 1).coerceAtLeast(0)) }, enabled = safeIdx > 0) {
                            Icon(Icons.AutoMirrored.Filled.KeyboardArrowLeft, contentDescription = "Previous image page", tint = PureWhite)
                        }
                        Text("${safeIdx + 1}/$totalPages", color = PureWhite, style = MaterialTheme.typography.labelLarge)
                        IconButton(onClick = { onPageChanged((safeIdx + 1).coerceAtMost(totalPages - 1)) }, enabled = safeIdx < totalPages - 1) {
                            Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = "Next image page", tint = PureWhite)
                        }
                    } else {
                        val page = content.pages.firstOrNull()
                        Text(
                            text = if (page != null) "${page.width}×${page.height}" else "Image",
                            color = Color(0xFF94A3B8),
                            style = MaterialTheme.typography.labelMedium,
                            modifier = Modifier.padding(start = 8.dp)
                        )
                    }
                }
                Row {
                    IconButton(onClick = { scale = (scale - 0.3f).coerceAtLeast(1f); if (scale == 1f) { offsetX = 0f; offsetY = 0f } }) {
                        Icon(Icons.Filled.ZoomOut, contentDescription = "Zoom out", tint = PureWhite)
                    }
                    IconButton(onClick = { scale = (scale + 0.3f).coerceAtMost(5f) }) {
                        Icon(Icons.Filled.ZoomIn, contentDescription = "Zoom in", tint = PureWhite)
                    }
                    IconButton(onClick = { rotation = (rotation + 90f) % 360f }) {
                        Icon(Icons.Filled.RotateRight, contentDescription = "Rotate 90°", tint = PureWhite)
                    }
                    IconButton(onClick = { scale = 1f; offsetX = 0f; offsetY = 0f; rotation = 0f }) {
                        Icon(Icons.Filled.FitScreen, contentDescription = "Fit screen", tint = PureWhite)
                    }
                }
            }
        }

        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .pointerInput(Unit) {
                    detectTransformGestures { _, pan, zoomChange, _ ->
                        scale = (scale * zoomChange).coerceIn(1f, 5f)
                        if (scale > 1f) {
                            offsetX += pan.x
                            offsetY += pan.y
                        } else {
                            offsetX = 0f
                            offsetY = 0f
                        }
                    }
                },
            contentAlignment = Alignment.Center
        ) {
            val transformMod = Modifier
                .fillMaxSize()
                .graphicsLayer(
                    scaleX = scale,
                    scaleY = scale,
                    translationX = offsetX,
                    translationY = offsetY,
                    rotationZ = rotation
                )

            when {
                content.isSvg && content.svgText != null -> {
                    AsyncImage(
                        model = ImageRequest.Builder(context)
                            .data(content.svgText.toByteArray(Charsets.UTF_8))
                            .build(),
                        imageLoader = imageLoader,
                        contentDescription = "SVG Vector Graphic",
                        contentScale = ContentScale.Fit,
                        modifier = transformMod
                    )
                }
                content.isAnimatedGif && content.sourceUri != null -> {
                    AsyncImage(
                        model = content.sourceUri,
                        imageLoader = imageLoader,
                        contentDescription = "Animated GIF",
                        contentScale = ContentScale.Fit,
                        modifier = transformMod
                    )
                }
                else -> {
                    val bmp = content.pages.getOrNull(safeIdx)?.bitmap
                    if (bmp != null) {
                        Image(
                            bitmap = bmp.asImageBitmap(),
                            contentDescription = "Document Image",
                            contentScale = ContentScale.Fit,
                            modifier = transformMod
                        )
                    }
                }
            }
        }

        if (content.exifSummary.isNotEmpty()) {
            Surface(color = DeepGraphite) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState())
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    content.exifSummary.forEach { (k, v) ->
                        Text("$k: $v", style = MaterialTheme.typography.labelSmall, color = Color(0xFFCBD5E1))
                    }
                }
            }
        }
    }
}

@Composable
fun ArchiveView(
    content: DocumentContent.ArchiveContent,
    onOpenEntry: (String, ByteArray) -> Unit,
    onExtractEntry: (String, ByteArray) -> Unit
) {
    var currentFolder by remember { mutableStateOf("") }
    val scope = rememberCoroutineScope()

    val visibleEntries = remember(content.entries, currentFolder) {
        val cleanFolder = currentFolder.trim('/')
        content.entries.filter { entry ->
            val parent = entry.parentDir.trim('/')
            parent == cleanFolder
        }.sortedWith(compareBy<ArchiveEntryItem> { !it.isDirectory }.thenBy { it.name.lowercase() })
    }

    Column(modifier = Modifier.fillMaxSize()) {
        Surface(tonalElevation = 2.dp, color = MaterialTheme.colorScheme.surface) {
            Column(modifier = Modifier.fillMaxWidth().padding(12.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Icon(Icons.Filled.Security, contentDescription = null, tint = SheetGreen, modifier = Modifier.size(18.dp))
                    Text(
                        text = "${content.archiveType} • ${content.entries.size} items • ${formatByteSize(content.totalUncompressedBytes)} uncompressed",
                        style = MaterialTheme.typography.labelMedium
                    )
                }
                content.warningMessage?.let { warn ->
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(warn, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
                }
                if (currentFolder.isNotEmpty()) {
                    Spacer(modifier = Modifier.height(6.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        TextButton(onClick = {
                            currentFolder = currentFolder.substringBeforeLast('/', "")
                        }) {
                            Icon(Icons.AutoMirrored.Filled.KeyboardArrowLeft, contentDescription = null)
                            Text("Up (${currentFolder})")
                        }
                    }
                }
            }
        }

        if (visibleEntries.isEmpty()) {
            Box(modifier = Modifier.fillMaxSize().padding(24.dp), contentAlignment = Alignment.Center) {
                Text(
                    text = if (content.entries.isEmpty()) "No extractable entries listed in this archive." else "This folder inside the archive is empty.",
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        } else {
            LazyColumn(
                modifier = Modifier.weight(1f).fillMaxWidth(),
                contentPadding = PaddingValues(14.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                items(visibleEntries, key = { it.path }) { entry ->
                    Card(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable {
                                if (entry.isDirectory) {
                                    currentFolder = entry.path.trimEnd('/')
                                } else {
                                    scope.launch {
                                        val bytes = content.extractEntryBytes(entry.path)
                                        if (bytes != null) onOpenEntry(entry.name, bytes)
                                    }
                                }
                            },
                        shape = RoundedCornerShape(14.dp),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = if (entry.isDirectory) Icons.Filled.Folder else Icons.Filled.InsertDriveFile,
                                contentDescription = null,
                                tint = if (entry.isDirectory) ElectricBlue else MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Spacer(modifier = Modifier.width(12.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(entry.name, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text(
                                    text = if (entry.isDirectory) "Folder"
                                    else "${entry.extension.uppercase().ifBlank { "FILE" }} • ${formatByteSize(entry.uncompressedSize)}" +
                                        if (entry.isSupportedDocument) " • Tap to view" else "",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = if (entry.isSupportedDocument) ElectricBlue else MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            if (!entry.isDirectory) {
                                IconButton(onClick = {
                                    scope.launch {
                                        val bytes = content.extractEntryBytes(entry.path)
                                        if (bytes != null) onExtractEntry(entry.name, bytes)
                                    }
                                }) {
                                    Icon(Icons.Filled.Download, contentDescription = "Extract file")
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
