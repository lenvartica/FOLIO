package com.example.ui.screens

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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Public
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.WarningAmber
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.example.data.local.DocumentRecordEntity
import com.example.data.local.EpubReaderTheme
import com.example.data.local.PdfPageTheme
import com.example.data.local.PdfViewMode
import com.example.data.local.ThemeMode
import com.example.data.local.UserSettings
import com.example.engine.DocumentFormat
import com.example.engine.SupportTier
import com.example.ui.components.DecanKonnectFooter
import com.example.ui.components.FolioLogoMark
import com.example.ui.components.FormatBadge
import com.example.ui.formatByteSize
import com.example.ui.theme.ElectricBlue
import com.example.ui.theme.SheetGreen
import com.example.ui.theme.SlideAmber
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(
    settings: UserSettings,
    onThemeModeChange: (ThemeMode) -> Unit,
    onHighContrastChange: (Boolean) -> Unit,
    onDyslexiaFontChange: (Boolean) -> Unit,
    onDefaultZoomChange: (Float) -> Unit,
    onReaderMarginChange: (Float) -> Unit,
    onUiScaleChange: (Float) -> Unit,
    onContinuousScrollChange: (Boolean) -> Unit,
    onPdfViewModeChange: (PdfViewMode) -> Unit,
    onPdfPageThemeChange: (PdfPageTheme) -> Unit,
    onAutoScrollSpeedChange: (Float) -> Unit,
    onLineWrapChange: (Boolean) -> Unit,
    onLineNumbersChange: (Boolean) -> Unit,
    onEpubFontSizeChange: (Float) -> Unit,
    onEpubLineHeightChange: (Float) -> Unit,
    onEpubReaderThemeChange: (EpubReaderTheme) -> Unit,
    onAutoLockChange: (Boolean) -> Unit,
    onSetSessionPin: (String) -> Unit,
    onNavigateRecents: () -> Unit,
    onNavigateFavorites: () -> Unit,
    onNavigateBookmarks: () -> Unit,
    onClearHistory: () -> Unit,
    onClearCache: () -> Unit,
    onClearAllMetadata: () -> Unit,
    onNavigateAbout: () -> Unit,
    onOpenWebsite: () -> Unit,
    modifier: Modifier = Modifier
) {
    var confirmClearAll by remember { mutableStateOf(false) }
    var showPinDialog by remember { mutableStateOf(false) }

    Scaffold(
        modifier = modifier.fillMaxSize(),
        topBar = {
            TopAppBar(title = { Text("Settings", fontWeight = FontWeight.Bold) })
        }
    ) { innerPadding ->
        Box(modifier = Modifier.fillMaxSize().padding(innerPadding)) {
            LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .widthIn(max = 820.dp)
                    .align(Alignment.TopCenter),
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                // Appearance & Accessibility
                item {
                    SectionCard(title = "Appearance & Accessibility") {
                        Text("App Theme", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Medium)
                        Spacer(modifier = Modifier.height(8.dp))
                        SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                            ThemeMode.entries.forEachIndexed { idx, mode ->
                                SegmentedButton(
                                    selected = settings.themeMode == mode,
                                    onClick = { onThemeModeChange(mode) },
                                    shape = SegmentedButtonDefaults.itemShape(idx, ThemeMode.entries.size),
                                    modifier = Modifier.testTag("theme_${mode.name}")
                                ) {
                                    Text(mode.label)
                                }
                            }
                        }
                        Spacer(modifier = Modifier.height(10.dp))
                        SettingSwitchRow(
                            title = "High-Contrast Mode",
                            subtitle = "Pure black and white surfaces with vivid focus highlights",
                            checked = settings.highContrastMode,
                            onCheckedChange = onHighContrastChange
                        )
                        SettingSwitchRow(
                            title = "Dyslexia-Friendly Font (Lexend)",
                            subtitle = "Use widely spaced Lexend typography across UI and reader",
                            checked = settings.dyslexiaFont,
                            onCheckedChange = onDyslexiaFontChange
                        )
                        Text(
                            text = "UI Text Scale: ${(settings.uiScale * 100).toInt()}%",
                            style = MaterialTheme.typography.titleSmall
                        )
                        Slider(
                            value = settings.uiScale,
                            onValueChange = onUiScaleChange,
                            valueRange = 0.85f..1.35f
                        )
                    }
                }

                // Reader & PDF Defaults
                item {
                    SectionCard(title = "Reader & PDF Preferences") {
                        Text(
                            text = "Default Zoom: ${(settings.defaultZoom * 100).toInt()}%",
                            style = MaterialTheme.typography.titleSmall
                        )
                        Slider(
                            value = settings.defaultZoom,
                            onValueChange = onDefaultZoomChange,
                            valueRange = 0.75f..2.5f
                        )

                        Text("Default PDF View Mode", style = MaterialTheme.typography.titleSmall)
                        Spacer(modifier = Modifier.height(6.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            PdfViewMode.entries.forEach { mode ->
                                FilterChip(
                                    selected = settings.pdfViewMode == mode,
                                    onClick = { onPdfViewModeChange(mode) },
                                    label = { Text(mode.label) }
                                )
                            }
                        }

                        Spacer(modifier = Modifier.height(8.dp))
                        Text("Default PDF Page Background", style = MaterialTheme.typography.titleSmall)
                        Spacer(modifier = Modifier.height(6.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            PdfPageTheme.entries.forEach { theme ->
                                FilterChip(
                                    selected = settings.pdfPageTheme == theme,
                                    onClick = { onPdfPageThemeChange(theme) },
                                    label = { Text(theme.label) }
                                )
                            }
                        }

                        Spacer(modifier = Modifier.height(8.dp))
                        Text(
                            text = "Auto-Scroll Speed: ${"%.1f".format(settings.autoScrollSpeed)}x",
                            style = MaterialTheme.typography.titleSmall
                        )
                        Slider(
                            value = settings.autoScrollSpeed,
                            onValueChange = onAutoScrollSpeedChange,
                            valueRange = 0.4f..2.5f
                        )

                        SettingSwitchRow(
                            title = "Continuous Page Scroll",
                            subtitle = "Scroll seamlessly across PDF pages",
                            checked = settings.continuousScroll,
                            onCheckedChange = onContinuousScrollChange
                        )
                        SettingSwitchRow(
                            title = "Wrap Lines in Text & Code",
                            subtitle = "Automatically wrap long lines in TXT, LOG, YAML, and JSON",
                            checked = settings.lineWrapText,
                            onCheckedChange = onLineWrapChange
                        )
                        SettingSwitchRow(
                            title = "Show Line Numbers",
                            subtitle = "Display line numbers in code and config viewers",
                            checked = settings.showLineNumbers,
                            onCheckedChange = onLineNumbersChange
                        )

                        Spacer(modifier = Modifier.height(8.dp))
                        Text(
                            text = "E-Book Font Size: ${settings.epubFontSizeSp.toInt()} sp",
                            style = MaterialTheme.typography.titleSmall
                        )
                        Slider(
                            value = settings.epubFontSizeSp,
                            onValueChange = onEpubFontSizeChange,
                            valueRange = 13f..26f
                        )
                        Text(
                            text = "Line Spacing: ${"%.2f".format(settings.epubLineHeightMultiplier)}x",
                            style = MaterialTheme.typography.titleSmall
                        )
                        Slider(
                            value = settings.epubLineHeightMultiplier,
                            onValueChange = onEpubLineHeightChange,
                            valueRange = 1.15f..2.2f
                        )
                        Text(
                            text = "Reader Margin: ${settings.readerMarginDp.toInt()} dp",
                            style = MaterialTheme.typography.titleSmall
                        )
                        Slider(
                            value = settings.readerMarginDp,
                            onValueChange = onReaderMarginChange,
                            valueRange = 8f..40f
                        )
                        Text("E-Book Reading Theme", style = MaterialTheme.typography.titleSmall)
                        Spacer(modifier = Modifier.height(6.dp))
                        SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                            EpubReaderTheme.entries.forEachIndexed { idx, theme ->
                                SegmentedButton(
                                    selected = settings.epubReaderTheme == theme,
                                    onClick = { onEpubReaderThemeChange(theme) },
                                    shape = SegmentedButtonDefaults.itemShape(idx, EpubReaderTheme.entries.size)
                                ) {
                                    Text(theme.label, maxLines = 1)
                                }
                            }
                        }
                    }
                }

                // Document Management
                item {
                    SectionCard(title = "Document Management") {
                        SettingActionRow(Icons.Filled.History, "Recent Documents", "View & manage reading history", onNavigateRecents)
                        SettingActionRow(Icons.Filled.Favorite, "Favorites", "Starred documents", onNavigateFavorites)
                        SettingActionRow(Icons.Filled.Bookmark, "Bookmarks", "Saved page and chapter markers", onNavigateBookmarks)
                        HorizontalDivider(modifier = Modifier.padding(vertical = 8.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                            OutlinedButton(
                                onClick = onClearHistory,
                                modifier = Modifier.weight(1f),
                                shape = RoundedCornerShape(12.dp)
                            ) {
                                Text("Clear History")
                            }
                            OutlinedButton(
                                onClick = onClearCache,
                                modifier = Modifier.weight(1f),
                                shape = RoundedCornerShape(12.dp)
                            ) {
                                Text("Clear Cache")
                            }
                        }
                    }
                }

                // Privacy & Security
                item {
                    SectionCard(title = "Privacy & Security") {
                        SettingSwitchRow(
                            title = "Session PIN Lock",
                            subtitle = if (settings.sessionLockPin.isBlank()) "Set a 4–6 digit PIN to lock Folio on launch"
                            else "Require PIN to unlock Folio when opened",
                            checked = settings.autoLockEnabled,
                            onCheckedChange = { enabled ->
                                if (enabled && settings.sessionLockPin.isBlank()) {
                                    showPinDialog = true
                                } else {
                                    onAutoLockChange(enabled)
                                }
                            }
                        )
                        OutlinedButton(
                            onClick = { showPinDialog = true },
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(12.dp)
                        ) {
                            Icon(Icons.Filled.Lock, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(if (settings.sessionLockPin.isBlank()) "Set Lock PIN" else "Change / Clear Lock PIN")
                        }
                        Spacer(modifier = Modifier.height(12.dp))
                        Row(verticalAlignment = Alignment.Top) {
                            Icon(Icons.Filled.Lock, contentDescription = null, tint = ElectricBlue, modifier = Modifier.size(20.dp))
                            Spacer(modifier = Modifier.width(10.dp))
                            Column {
                                Text(
                                    text = "On-Device Reading & Opt-In AI",
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.SemiBold
                                )
                                Text(
                                    text = "Folio opens and converts documents directly on your device with zero broad storage permissions. Cloud AI features (summaries, Q&A, translation, OCR) run only when you tap an AI tool.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                        Spacer(modifier = Modifier.height(12.dp))
                        OutlinedButton(
                            onClick = { confirmClearAll = true },
                            colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.error),
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(12.dp)
                        ) {
                            Icon(Icons.Filled.DeleteSweep, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(8.dp))
                            Text("Clear All Stored Metadata")
                        }
                    }
                }

                // About Folio Card
                item {
                    SectionCard(title = "About Folio") {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            FolioLogoMark(size = 50.dp, darkTile = true)
                            Spacer(modifier = Modifier.width(12.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text("Folio", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                                Text("Universal Document Viewer • Version 2.0.0", style = MaterialTheme.typography.bodySmall)
                                Text("Made by Decan Konnect.", style = MaterialTheme.typography.labelMedium, color = ElectricBlue)
                            }
                        }
                        Spacer(modifier = Modifier.height(12.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                            Button(
                                onClick = onNavigateAbout,
                                modifier = Modifier.weight(1f).testTag("settings_about_button"),
                                shape = RoundedCornerShape(12.dp)
                            ) {
                                Text("About & Formats")
                            }
                            OutlinedButton(
                                onClick = onOpenWebsite,
                                modifier = Modifier.weight(1f).testTag("settings_website_button"),
                                shape = RoundedCornerShape(12.dp)
                            ) {
                                Text("decankonnect.co.ke")
                            }
                        }
                    }
                }

                item { DecanKonnectFooter() }
            }
        }
    }

    if (showPinDialog) {
        var pinInput by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showPinDialog = false },
            title = { Text("Configure Session Lock PIN") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Enter a 4–6 digit PIN. Leave blank and tap Save to disable PIN protection.", style = MaterialTheme.typography.bodySmall)
                    OutlinedTextField(
                        value = pinInput,
                        onValueChange = { if (it.length <= 6 && it.all(Char::isDigit)) pinInput = it },
                        label = { Text("PIN") },
                        visualTransformation = PasswordVisualTransformation(),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    onSetSessionPin(pinInput)
                    onAutoLockChange(pinInput.length >= 4)
                    showPinDialog = false
                }) { Text("Save") }
            },
            dismissButton = { TextButton(onClick = { showPinDialog = false }) { Text("Cancel") } }
        )
    }

    if (confirmClearAll) {
        AlertDialog(
            onDismissRequest = { confirmClearAll = false },
            title = { Text("Clear Stored Metadata?") },
            text = { Text("This removes your library entries, reading progress, favorites, annotations, and bookmarks from Folio. Your original files on device storage will not be deleted.") },
            confirmButton = {
                TextButton(onClick = { confirmClearAll = false; onClearAllMetadata() }) {
                    Text("Clear All", color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = {
                TextButton(onClick = { confirmClearAll = false }) { Text("Cancel") }
            }
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AboutFolioScreen(
    onBack: () -> Unit,
    onOpenWebsite: () -> Unit
) {
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("About Folio", fontWeight = FontWeight.Bold) },
                navigationIcon = {
                    IconButton(onClick = onBack, modifier = Modifier.minimumInteractiveComponentSize()) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    }
                }
            )
        }
    ) { innerPadding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            item {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(22.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(22.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        FolioLogoMark(size = 76.dp, darkTile = true)
                        Spacer(modifier = Modifier.height(14.dp))
                        Text("Folio", style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
                        Text("Universal Document Viewer", style = MaterialTheme.typography.titleMedium, color = ElectricBlue)
                        Text("Version 2.0.0", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Spacer(modifier = Modifier.height(14.dp))
                        HorizontalDivider()
                        Spacer(modifier = Modifier.height(14.dp))
                        Text("Made by Decan Konnect.", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                        Text("Building Technology for the World.", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Spacer(modifier = Modifier.height(6.dp))
                        Text("https://decankonnect.co.ke", style = MaterialTheme.typography.labelMedium, color = ElectricBlue)
                        Spacer(modifier = Modifier.height(14.dp))
                        Button(
                            onClick = onOpenWebsite,
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.testTag("about_open_website_button")
                        ) {
                            Icon(Icons.Filled.Public, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(8.dp))
                            Text("Visit Decan Konnect")
                        }
                    }
                }
            }

            item {
                Text(
                    text = "Format Compatibility Matrix",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold
                )
            }

            val formats = DocumentFormat.entries.filter { it != DocumentFormat.UNKNOWN }
            items(formats.size) { idx ->
                val fmt = formats[idx]
                val tierColor = when (fmt.supportTier) {
                    SupportTier.FULL -> SheetGreen
                    SupportTier.PARTIAL -> SlideAmber
                    SupportTier.UNSUPPORTED -> MaterialTheme.colorScheme.onSurfaceVariant
                }
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(14.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
                ) {
                    Column(modifier = Modifier.padding(14.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(fmt.displayName, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                            Surface(
                                color = tierColor.copy(alpha = 0.14f),
                                shape = RoundedCornerShape(8.dp)
                            ) {
                                Text(
                                    text = fmt.supportTier.label,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = tierColor,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                                )
                            }
                        }
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = fmt.extensions.joinToString(", ") { ".${it.uppercase()}" },
                            style = MaterialTheme.typography.labelSmall,
                            color = ElectricBlue
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = fmt.description,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FileInfoScreen(
    record: DocumentRecordEntity?,
    onBack: () -> Unit,
    onOpenDocument: (DocumentRecordEntity) -> Unit,
    onShare: (DocumentRecordEntity) -> Unit,
    onOpenExternal: (DocumentRecordEntity) -> Unit
) {
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("File Information", fontWeight = FontWeight.Bold) },
                navigationIcon = {
                    IconButton(onClick = onBack, modifier = Modifier.minimumInteractiveComponentSize()) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    }
                }
            )
        }
    ) { innerPadding ->
        if (record == null) {
            Box(modifier = Modifier.fillMaxSize().padding(innerPadding), contentAlignment = Alignment.Center) {
                Text("No file selected.")
            }
            return@Scaffold
        }
        val fmt = remember(record.formatId) { DocumentFormat.fromId(record.formatId) }
        val dateStr = remember(record.lastModified) {
            SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.getDefault()).format(Date(record.lastModified))
        }
        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(innerPadding),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            item {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(18.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
                ) {
                    Row(
                        modifier = Modifier.padding(16.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        FormatBadge(record.extension, fmt.category)
                        Spacer(modifier = Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(record.displayName, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                            Text(fmt.displayName, style = MaterialTheme.typography.bodySmall, color = ElectricBlue)
                            Text(fmt.supportTier.label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
            }

            item {
                SectionCard(title = "Document Metadata") {
                    InfoLine("File Name", record.displayName)
                    InfoLine("Folder", record.folderName)
                    InfoLine("Extension", ".${record.extension.uppercase()}")
                    InfoLine("MIME Type", record.mimeType)
                    InfoLine("Category", fmt.category.displayName)
                    InfoLine("File Size", "${formatByteSize(record.sizeBytes)} (${record.sizeBytes} bytes)")
                    InfoLine("Modified", dateStr)
                    InfoLine("Pages / Sections", record.totalPages.toString())
                    if (record.wordCount > 0) InfoLine("Word Count", record.wordCount.toString())
                    if (record.checksumSha256.isNotBlank()) InfoLine("SHA-256", record.checksumSha256.take(24) + "…")
                    InfoLine("Reading Progress", "${(record.readingProgress * 100).toInt()}%")
                    record.title?.let { InfoLine("Document Title", it) }
                    record.author?.let { InfoLine("Author", it) }
                    InfoLine("Storage Location", record.uriString)
                }
            }

            item {
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                    Button(
                        onClick = { onOpenDocument(record) },
                        modifier = Modifier.weight(1f),
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Icon(Icons.Filled.FolderOpen, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Open")
                    }
                    OutlinedButton(
                        onClick = { onShare(record) },
                        modifier = Modifier.weight(1f),
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Icon(Icons.Filled.Share, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Share")
                    }
                }
                Spacer(modifier = Modifier.height(8.dp))
                OutlinedButton(
                    onClick = { onOpenExternal(record) },
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Icon(Icons.AutoMirrored.Filled.OpenInNew, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Open with External App")
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun UnsupportedFormatScreen(
    title: String,
    reason: String,
    format: DocumentFormat,
    canOpenExternal: Boolean,
    onOpenExternal: () -> Unit,
    onBack: () -> Unit
) {
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Format Notice", fontWeight = FontWeight.Bold) },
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
            Icon(
                imageVector = Icons.Filled.WarningAmber,
                contentDescription = null,
                tint = SlideAmber,
                modifier = Modifier.size(56.dp)
            )
            Spacer(modifier = Modifier.height(14.dp))
            Text(title, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
            Spacer(modifier = Modifier.height(6.dp))
            Surface(color = MaterialTheme.colorScheme.surfaceVariant, shape = RoundedCornerShape(8.dp)) {
                Text(
                    text = "${format.displayName} • ${format.supportTier.label}",
                    style = MaterialTheme.typography.labelMedium,
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                )
            }
            Spacer(modifier = Modifier.height(14.dp))
            Text(
                text = reason,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = androidx.compose.ui.text.style.TextAlign.Center
            )
            Spacer(modifier = Modifier.height(22.dp))
            if (canOpenExternal) {
                Button(
                    onClick = onOpenExternal,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.testTag("unsupported_open_external_button")
                ) {
                    Icon(Icons.AutoMirrored.Filled.OpenInNew, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Open with External App")
                }
                Spacer(modifier = Modifier.height(10.dp))
            }
            OutlinedButton(onClick = onBack, shape = RoundedCornerShape(12.dp)) {
                Text("Return to Library")
            }
        }
    }
}

@Composable
private fun SectionCard(title: String, content: @Composable () -> Unit) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, color = ElectricBlue)
            Spacer(modifier = Modifier.height(12.dp))
            content()
        }
    }
}

@Composable
private fun SettingSwitchRow(title: String, subtitle: String, checked: Boolean, onCheckedChange: (Boolean) -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleSmall)
            Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}

@Composable
private fun SettingActionRow(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    title: String,
    subtitle: String,
    onClick: () -> Unit
) {
    Surface(
        onClick = onClick,
        color = MaterialTheme.colorScheme.surface,
        shape = RoundedCornerShape(10.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier.padding(vertical = 10.dp, horizontal = 4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(icon, contentDescription = null, tint = ElectricBlue, modifier = Modifier.size(22.dp))
            Spacer(modifier = Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Medium)
                Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

@Composable
private fun InfoLine(label: String, value: String) {
    Column(modifier = Modifier.padding(vertical = 4.dp)) {
        Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(value, style = MaterialTheme.typography.bodyMedium)
    }
}
