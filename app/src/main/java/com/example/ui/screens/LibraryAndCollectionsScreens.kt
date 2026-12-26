package com.example.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Sort
import androidx.compose.material.icons.automirrored.filled.ViewList
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.Checklist
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.CreateNewFolder
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.DriveFileMove
import androidx.compose.material.icons.filled.FindInPage
import androidx.compose.material.icons.filled.GridView
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.local.BookmarkEntity
import com.example.data.local.DocumentRecordEntity
import com.example.data.local.FolderEntity
import com.example.data.local.LibrarySortOption
import com.example.engine.DocumentCategory
import com.example.engine.DocumentFormat
import com.example.ui.LibraryFilterState
import com.example.ui.components.DocumentRowCard
import com.example.ui.components.FormatBadge
import com.example.ui.formatByteSize
import com.example.ui.theme.ElectricBlue
import com.example.ui.theme.PureWhite
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DocumentLibraryScreen(
    documents: List<DocumentRecordEntity>,
    folders: List<FolderEntity>,
    filterState: LibraryFilterState,
    globalSearchResults: List<Pair<DocumentRecordEntity, String>>,
    isGlobalSearching: Boolean,
    duplicateGroups: Map<String, List<DocumentRecordEntity>>,
    onQueryChange: (String) -> Unit,
    onRunGlobalSearch: (String) -> Unit,
    onSelectCategory: (DocumentCategory?) -> Unit,
    onSelectFolder: (String?) -> Unit,
    onCreateFolder: (String) -> Unit,
    onSelectSort: (LibrarySortOption) -> Unit,
    onToggleGridView: () -> Unit,
    onScanDuplicates: () -> Unit,
    onImportFiles: () -> Unit,
    onImportImagesAsPdf: () -> Unit,
    onOpenDocument: (DocumentRecordEntity) -> Unit,
    onToggleFavorite: (DocumentRecordEntity) -> Unit,
    onInfo: (DocumentRecordEntity) -> Unit,
    onShare: (DocumentRecordEntity) -> Unit,
    onRename: (DocumentRecordEntity, String) -> Unit,
    onDuplicate: (DocumentRecordEntity) -> Unit,
    onMoveToFolder: (DocumentRecordEntity, String) -> Unit,
    onBatchDelete: (List<String>) -> Unit,
    onBatchMove: (List<String>, String) -> Unit,
    onDelete: (DocumentRecordEntity) -> Unit,
    modifier: Modifier = Modifier
) {
    var sortMenuOpen by remember { mutableStateOf(false) }
    var showNewFolderDialog by remember { mutableStateOf(false) }
    var renameTarget by remember { mutableStateOf<DocumentRecordEntity?>(null) }
    var moveTarget by remember { mutableStateOf<DocumentRecordEntity?>(null) }
    var showBatchMoveDialog by remember { mutableStateOf(false) }
    var showGlobalResults by remember { mutableStateOf(false) }
    var selectionMode by remember { mutableStateOf(false) }
    val selectedIds = remember { mutableStateListOf<String>() }

    val availableFolderNames = remember(folders) {
        (listOf("General") + folders.map { it.name }).distinct()
    }

    Scaffold(
        modifier = modifier.fillMaxSize(),
        topBar = {
            if (selectionMode) {
                TopAppBar(
                    title = { Text("${selectedIds.size} selected", fontWeight = FontWeight.Bold) },
                    navigationIcon = {
                        IconButton(
                            onClick = { selectionMode = false; selectedIds.clear() },
                            modifier = Modifier.minimumInteractiveComponentSize()
                        ) {
                            Icon(Icons.Filled.Close, contentDescription = "Exit selection mode")
                        }
                    },
                    actions = {
                        IconButton(
                            onClick = { if (selectedIds.isNotEmpty()) showBatchMoveDialog = true },
                            modifier = Modifier.minimumInteractiveComponentSize()
                        ) {
                            Icon(Icons.Filled.DriveFileMove, contentDescription = "Move selected to folder")
                        }
                        IconButton(
                            onClick = {
                                if (selectedIds.isNotEmpty()) {
                                    onBatchDelete(selectedIds.toList())
                                    selectedIds.clear()
                                    selectionMode = false
                                }
                            },
                            modifier = Modifier.minimumInteractiveComponentSize()
                        ) {
                            Icon(Icons.Filled.DeleteOutline, contentDescription = "Delete selected")
                        }
                    }
                )
            } else {
                TopAppBar(
                    title = { Text("Document Library", fontWeight = FontWeight.Bold) },
                    actions = {
                        IconButton(
                            onClick = onImportImagesAsPdf,
                            modifier = Modifier.minimumInteractiveComponentSize().testTag("library_images_to_pdf_btn")
                        ) {
                            Icon(Icons.Filled.Image, contentDescription = "Convert images to PDF")
                        }
                        IconButton(
                            onClick = { selectionMode = true; selectedIds.clear() },
                            modifier = Modifier.minimumInteractiveComponentSize().testTag("library_batch_select_btn")
                        ) {
                            Icon(Icons.Filled.Checklist, contentDescription = "Batch select")
                        }
                        IconButton(
                            onClick = onToggleGridView,
                            modifier = Modifier.minimumInteractiveComponentSize().testTag("library_view_toggle_btn")
                        ) {
                            Icon(
                                if (filterState.isGridView) Icons.AutoMirrored.Filled.ViewList else Icons.Filled.GridView,
                                contentDescription = if (filterState.isGridView) "Switch to list view" else "Switch to grid view"
                            )
                        }
                        Box {
                            IconButton(
                                onClick = { sortMenuOpen = true },
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .testTag("library_sort_button")
                            ) {
                                Icon(Icons.AutoMirrored.Filled.Sort, contentDescription = "Sort documents")
                            }
                            DropdownMenu(expanded = sortMenuOpen, onDismissRequest = { sortMenuOpen = false }) {
                                LibrarySortOption.entries.forEach { option ->
                                    DropdownMenuItem(
                                        text = {
                                            Text(
                                                text = option.label,
                                                fontWeight = if (filterState.sortOption == option) FontWeight.Bold else FontWeight.Normal,
                                                color = if (filterState.sortOption == option) ElectricBlue else MaterialTheme.colorScheme.onSurface
                                            )
                                        },
                                        onClick = {
                                            sortMenuOpen = false
                                            onSelectSort(option)
                                        }
                                    )
                                }
                                DropdownMenuItem(
                                    text = { Text("Scan for Duplicates") },
                                    leadingIcon = { Icon(Icons.Filled.ContentCopy, contentDescription = null) },
                                    onClick = { sortMenuOpen = false; onScanDuplicates() }
                                )
                            }
                        }
                    }
                )
            }
        },
        floatingActionButton = {
            if (!selectionMode) {
                FloatingActionButton(
                    onClick = onImportFiles,
                    containerColor = ElectricBlue,
                    contentColor = PureWhite,
                    modifier = Modifier.testTag("library_import_fab")
                ) {
                    Icon(Icons.Filled.Add, contentDescription = "Import documents")
                }
            }
        }
    ) { innerPadding ->
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            val isWideTablet = maxWidth >= 720.dp
            val useGrid = filterState.isGridView || isWideTablet
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .widthIn(max = 1100.dp)
                    .align(Alignment.TopCenter)
                    .padding(horizontal = 16.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedTextField(
                        value = filterState.query,
                        onValueChange = {
                            onQueryChange(it)
                            if (it.isBlank()) showGlobalResults = false
                        },
                        placeholder = { Text("Search name, folder, or content...") },
                        leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
                        trailingIcon = {
                            if (filterState.query.isNotEmpty()) {
                                IconButton(
                                    onClick = { onQueryChange(""); showGlobalResults = false },
                                    modifier = Modifier.minimumInteractiveComponentSize()
                                ) {
                                    Icon(Icons.Filled.Clear, contentDescription = "Clear search")
                                }
                            }
                        },
                        singleLine = true,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .weight(1f)
                            .testTag("library_search_input")
                    )
                    if (filterState.query.isNotBlank()) {
                        IconButton(
                            onClick = {
                                showGlobalResults = true
                                onRunGlobalSearch(filterState.query)
                            },
                            modifier = Modifier.minimumInteractiveComponentSize().testTag("library_global_search_btn")
                        ) {
                            Icon(Icons.Filled.FindInPage, contentDescription = "Search inside all documents", tint = ElectricBlue)
                        }
                    }
                }

                // Duplicate detection banner
                AnimatedVisibility(visible = duplicateGroups.isNotEmpty()) {
                    Surface(
                        color = MaterialTheme.colorScheme.tertiaryContainer,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth().padding(top = 8.dp)
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(Icons.Filled.ContentCopy, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(8.dp))
                            Text(
                                text = "${duplicateGroups.size} duplicate group(s) detected by content hash.",
                                style = MaterialTheme.typography.labelMedium,
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.height(8.dp))

                // Folders filter row + New Folder button
                LazyRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    item {
                        AssistChip(
                            onClick = { showNewFolderDialog = true },
                            label = { Text("Folder") },
                            leadingIcon = { Icon(Icons.Filled.CreateNewFolder, contentDescription = null, modifier = Modifier.size(16.dp)) },
                            modifier = Modifier.testTag("library_new_folder_btn")
                        )
                    }
                    item {
                        FilterChip(
                            selected = filterState.selectedFolder == null,
                            onClick = { onSelectFolder(null) },
                            label = { Text("All Folders") }
                        )
                    }
                    items(availableFolderNames) { folderName ->
                        FilterChip(
                            selected = filterState.selectedFolder == folderName,
                            onClick = { onSelectFolder(if (filterState.selectedFolder == folderName) null else folderName) },
                            label = { Text(folderName) }
                        )
                    }
                }

                // Category chips row
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    item {
                        FilterChip(
                            selected = filterState.selectedCategory == null,
                            onClick = { onSelectCategory(null) },
                            label = { Text("All Types") }
                        )
                    }
                    items(DocumentCategory.entries) { cat ->
                        FilterChip(
                            selected = filterState.selectedCategory == cat,
                            onClick = { onSelectCategory(if (filterState.selectedCategory == cat) null else cat) },
                            label = { Text(cat.displayName) }
                        )
                    }
                }
                Spacer(modifier = Modifier.height(8.dp))

                if (showGlobalResults) {
                    Surface(
                        color = MaterialTheme.colorScheme.surfaceContainerHigh,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.fillMaxWidth().padding(bottom = 10.dp)
                    ) {
                        Column(modifier = Modifier.padding(12.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text("Content Search Results", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                                TextButton(onClick = { showGlobalResults = false }) { Text("Hide") }
                            }
                            if (isGlobalSearching) {
                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                                    Text("Scanning library documents...", style = MaterialTheme.typography.bodySmall)
                                }
                            } else if (globalSearchResults.isEmpty()) {
                                Text("No matches found inside your documents.", style = MaterialTheme.typography.bodySmall)
                            } else {
                                globalSearchResults.take(8).forEach { (doc, snippet) ->
                                    Column(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clickable { onOpenDocument(doc) }
                                            .padding(vertical = 6.dp)
                                    ) {
                                        Text(doc.displayName, style = MaterialTheme.typography.labelLarge, color = ElectricBlue, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                        Text(snippet, style = MaterialTheme.typography.bodySmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
                                    }
                                }
                            }
                        }
                    }
                }

                if (documents.isEmpty()) {
                    EmptyLibraryPlaceholder(
                        title = "No matching documents",
                        subtitle = "Import PDF, Office, EPUB, spreadsheet, text, image, or archive files from your device.",
                        ctaLabel = "Import Documents",
                        onCta = onImportFiles
                    )
                } else if (useGrid) {
                    LazyVerticalGrid(
                        columns = GridCells.Adaptive(minSize = if (isWideTablet) 300.dp else 160.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        contentPadding = PaddingValues(bottom = 88.dp)
                    ) {
                        items(documents, key = { it.id }) { doc ->
                            val isSelected = selectedIds.contains(doc.id)
                            DocumentGridCard(
                                record = doc,
                                selectionMode = selectionMode,
                                isSelected = isSelected,
                                onToggleSelect = {
                                    if (isSelected) selectedIds.remove(doc.id) else selectedIds.add(doc.id)
                                },
                                onOpen = { onOpenDocument(doc) }
                            )
                        }
                    }
                } else {
                    LazyColumn(
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                        contentPadding = PaddingValues(bottom = 88.dp)
                    ) {
                        items(documents, key = { it.id }) { doc ->
                            val isSelected = selectedIds.contains(doc.id)
                            DocumentRowCard(
                                record = doc,
                                onOpen = { onOpenDocument(doc) },
                                onToggleFavorite = { onToggleFavorite(doc) },
                                onInfo = { onInfo(doc) },
                                onShare = { onShare(doc) },
                                onRename = { renameTarget = doc },
                                onDuplicate = { onDuplicate(doc) },
                                onMoveToFolder = { moveTarget = doc },
                                onDelete = { onDelete(doc) },
                                selectionMode = selectionMode,
                                isSelected = isSelected,
                                onToggleSelect = {
                                    if (isSelected) selectedIds.remove(doc.id) else selectedIds.add(doc.id)
                                }
                            )
                        }
                    }
                }
            }
        }
    }

    if (showNewFolderDialog) {
        var name by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showNewFolderDialog = false },
            title = { Text("New Folder") },
            text = {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("Folder name") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        if (name.isNotBlank()) onCreateFolder(name.trim())
                        showNewFolderDialog = false
                    }
                ) { Text("Create") }
            },
            dismissButton = { TextButton(onClick = { showNewFolderDialog = false }) { Text("Cancel") } }
        )
    }

    renameTarget?.let { target ->
        var newName by remember(target.id) { mutableStateOf(target.displayName) }
        AlertDialog(
            onDismissRequest = { renameTarget = null },
            title = { Text("Rename Document") },
            text = {
                OutlinedTextField(
                    value = newName,
                    onValueChange = { newName = it },
                    label = { Text("Display Name") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    if (newName.isNotBlank()) onRename(target, newName.trim())
                    renameTarget = null
                }) { Text("Save") }
            },
            dismissButton = { TextButton(onClick = { renameTarget = null }) { Text("Cancel") } }
        )
    }

    moveTarget?.let { target ->
        AlertDialog(
            onDismissRequest = { moveTarget = null },
            title = { Text("Move to Folder") },
            text = {
                Column {
                    availableFolderNames.forEach { f ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    onMoveToFolder(target, f)
                                    moveTarget = null
                                }
                                .padding(vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(Icons.Filled.DriveFileMove, contentDescription = null, tint = ElectricBlue)
                            Spacer(Modifier.width(10.dp))
                            Text(f, fontWeight = if (target.folderName == f) FontWeight.Bold else FontWeight.Normal)
                        }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { moveTarget = null }) { Text("Close") } }
        )
    }

    if (showBatchMoveDialog) {
        AlertDialog(
            onDismissRequest = { showBatchMoveDialog = false },
            title = { Text("Move ${selectedIds.size} Document(s)") },
            text = {
                Column {
                    availableFolderNames.forEach { f ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    onBatchMove(selectedIds.toList(), f)
                                    selectedIds.clear()
                                    selectionMode = false
                                    showBatchMoveDialog = false
                                }
                                .padding(vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(Icons.Filled.DriveFileMove, contentDescription = null, tint = ElectricBlue)
                            Spacer(Modifier.width(10.dp))
                            Text(f)
                        }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { showBatchMoveDialog = false }) { Text("Close") } }
        )
    }
}

@Composable
private fun DocumentGridCard(
    record: DocumentRecordEntity,
    selectionMode: Boolean,
    isSelected: Boolean,
    onToggleSelect: () -> Unit,
    onOpen: () -> Unit
) {
    val format = remember(record.formatId) { DocumentFormat.fromId(record.formatId) }
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { if (selectionMode) onToggleSelect() else onOpen() }
            .testTag("grid_doc_${record.id}"),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(
            containerColor = if (isSelected) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.5f)
            else MaterialTheme.colorScheme.surface
        ),
        elevation = CardDefaults.cardElevation(defaultElevation = 1.dp)
    ) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                FormatBadge(extension = record.extension, category = format.category)
                if (selectionMode) {
                    androidx.compose.material3.Checkbox(
                        checked = isSelected,
                        onCheckedChange = { onToggleSelect() },
                        modifier = Modifier.minimumInteractiveComponentSize()
                    )
                }
            }
            Text(record.displayName, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Text(
                "${formatByteSize(record.sizeBytes)} • ${record.folderName}",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RecentDocumentsScreen(
    recentDocuments: List<DocumentRecordEntity>,
    onBack: () -> Unit,
    onClearHistory: () -> Unit,
    onOpenDocument: (DocumentRecordEntity) -> Unit,
    onToggleFavorite: (DocumentRecordEntity) -> Unit,
    onRemoveRecent: (DocumentRecordEntity) -> Unit,
    onInfo: (DocumentRecordEntity) -> Unit,
    onShare: (DocumentRecordEntity) -> Unit
) {
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Recent Documents", fontWeight = FontWeight.Bold) },
                navigationIcon = {
                    IconButton(onClick = onBack, modifier = Modifier.minimumInteractiveComponentSize()) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    }
                },
                actions = {
                    if (recentDocuments.isNotEmpty()) {
                        TextButton(onClick = onClearHistory) {
                            Text("Clear History")
                        }
                    }
                }
            )
        }
    ) { innerPadding ->
        if (recentDocuments.isEmpty()) {
            Box(modifier = Modifier.fillMaxSize().padding(innerPadding)) {
                EmptyLibraryPlaceholder(
                    title = "No recent documents",
                    subtitle = "Documents you open in Folio appear here for instant resumption.",
                    ctaLabel = "Back to Home",
                    onCta = onBack
                )
            }
        } else {
            LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding),
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                items(recentDocuments, key = { it.id }) { doc ->
                    DocumentRowCard(
                        record = doc,
                        onOpen = { onOpenDocument(doc) },
                        onToggleFavorite = { onToggleFavorite(doc) },
                        onInfo = { onInfo(doc) },
                        onShare = { onShare(doc) },
                        onRemoveRecent = { onRemoveRecent(doc) }
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FavoritesScreen(
    favoriteDocuments: List<DocumentRecordEntity>,
    onBack: () -> Unit,
    onOpenDocument: (DocumentRecordEntity) -> Unit,
    onToggleFavorite: (DocumentRecordEntity) -> Unit,
    onInfo: (DocumentRecordEntity) -> Unit,
    onShare: (DocumentRecordEntity) -> Unit
) {
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Favorites", fontWeight = FontWeight.Bold) },
                navigationIcon = {
                    IconButton(onClick = onBack, modifier = Modifier.minimumInteractiveComponentSize()) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    }
                }
            )
        }
    ) { innerPadding ->
        if (favoriteDocuments.isEmpty()) {
            Box(modifier = Modifier.fillMaxSize().padding(innerPadding)) {
                EmptyLibraryPlaceholder(
                    title = "No favorite documents yet",
                    subtitle = "Tap the heart icon on any document to pin it to your Favorites.",
                    ctaLabel = "Back",
                    onCta = onBack
                )
            }
        } else {
            LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding),
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                items(favoriteDocuments, key = { it.id }) { doc ->
                    DocumentRowCard(
                        record = doc,
                        onOpen = { onOpenDocument(doc) },
                        onToggleFavorite = { onToggleFavorite(doc) },
                        onInfo = { onInfo(doc) },
                        onShare = { onShare(doc) }
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BookmarksScreen(
    bookmarks: List<BookmarkEntity>,
    onOpenBookmark: (BookmarkEntity) -> Unit,
    onDeleteBookmark: (BookmarkEntity) -> Unit,
    modifier: Modifier = Modifier
) {
    Scaffold(
        modifier = modifier.fillMaxSize(),
        topBar = {
            TopAppBar(
                title = { Text("Bookmarks", fontWeight = FontWeight.Bold) }
            )
        }
    ) { innerPadding ->
        if (bookmarks.isEmpty()) {
            Box(modifier = Modifier.fillMaxSize().padding(innerPadding)) {
                EmptyLibraryPlaceholder(
                    title = "No saved bookmarks",
                    subtitle = "Open any PDF, Word doc, e-book, or presentation and tap Bookmark to save exact positions.",
                    ctaLabel = null,
                    onCta = {}
                )
            }
        } else {
            LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding),
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                items(bookmarks, key = { it.id }) { bm ->
                    Card(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { onOpenBookmark(bm) },
                        shape = RoundedCornerShape(16.dp),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(14.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Bookmark,
                                contentDescription = null,
                                tint = ElectricBlue,
                                modifier = Modifier.size(28.dp)
                            )
                            Spacer(modifier = Modifier.width(12.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = bm.label,
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = bm.documentName,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                if (bm.note.isNotBlank()) {
                                    Text(
                                        text = bm.note,
                                        style = MaterialTheme.typography.bodySmall,
                                        maxLines = 2
                                    )
                                }
                                val dateStr = remember(bm.createdAt) {
                                    SimpleDateFormat("MMM d, HH:mm", Locale.getDefault()).format(Date(bm.createdAt))
                                }
                                Text(
                                    text = "Position ${bm.pageIndex + 1} • $dateStr",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            IconButton(
                                onClick = { onDeleteBookmark(bm) },
                                modifier = Modifier.minimumInteractiveComponentSize()
                            ) {
                                Icon(Icons.Filled.DeleteOutline, contentDescription = "Delete bookmark")
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun EmptyLibraryPlaceholder(
    title: String,
    subtitle: String,
    ctaLabel: String?,
    onCta: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(28.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Image(
            painter = painterResource(id = R.drawable.img_empty_library),
            contentDescription = title,
            contentScale = ContentScale.Crop,
            modifier = Modifier
                .size(width = 210.dp, height = 158.dp)
                .clip(RoundedCornerShape(20.dp))
        )
        Spacer(modifier = Modifier.height(18.dp))
        Text(
            text = title,
            style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.SemiBold
        )
        Spacer(modifier = Modifier.height(6.dp))
        Text(
            text = subtitle,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = androidx.compose.ui.text.style.TextAlign.Center
        )
        if (ctaLabel != null) {
            Spacer(modifier = Modifier.height(16.dp))
            Button(onClick = onCta, shape = RoundedCornerShape(12.dp)) {
                Text(ctaLabel)
            }
        }
    }
}
