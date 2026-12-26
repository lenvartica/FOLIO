package com.example.ui

import android.app.Application
import android.content.Context
import android.graphics.BitmapFactory
import android.net.Uri
import android.util.Log
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.FolioApplication
import com.example.ai.AiChatMessage
import com.example.ai.AiDocumentAction
import com.example.ai.FolioAiService
import com.example.data.local.AnnotationEntity
import com.example.data.local.BookmarkEntity
import com.example.data.local.DocumentRecordEntity
import com.example.data.local.EpubReaderTheme
import com.example.data.local.FolderEntity
import com.example.data.local.LibrarySortOption
import com.example.data.local.PdfPageTheme
import com.example.data.local.PdfViewMode
import com.example.data.local.ThemeMode
import com.example.data.local.UserSettings
import com.example.engine.DocumentCategory
import com.example.engine.DocumentContent
import com.example.engine.DocumentFormat
import com.example.engine.DocumentOpenResult
import com.example.engine.DocumentSession
import com.example.engine.DocumentSource
import com.example.engine.PdfToolsEngine
import com.example.engine.SearchHit
import com.example.platform.ReadAloudManager
import com.example.platform.ReadAloudState
import com.example.ui.viewer.AiSheetState
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class OpenDocumentTab(
    val id: String,
    val title: String,
    val formatExt: String,
    val record: DocumentRecordEntity?,
    val session: DocumentSession? = null,
    val currentPage: Int = 0
)

sealed interface ViewerState {
    data object Idle : ViewerState
    data class Loading(val documentName: String) : ViewerState
    data class PasswordPrompt(
        val record: DocumentRecordEntity?,
        val transientSource: DocumentSource?,
        val message: String
    ) : ViewerState
    data class Ready(
        val session: DocumentSession,
        val record: DocumentRecordEntity?,
        val currentPage: Int = 0,
        val searchQuery: String = "",
        val searchHits: List<SearchHit> = emptyList(),
        val activeHitIndex: Int = 0,
        val isFullScreen: Boolean = false
    ) : ViewerState
    data class UnsupportedOrError(
        val title: String,
        val message: String,
        val format: DocumentFormat,
        val record: DocumentRecordEntity?,
        val source: DocumentSource?
    ) : ViewerState
}

data class LibraryFilterState(
    val query: String = "",
    val selectedCategory: DocumentCategory? = null,
    val selectedFolder: String? = null,
    val sortOption: LibrarySortOption = LibrarySortOption.RECENT,
    val isGridView: Boolean = false
)

class FolioViewModel(application: Application) : AndroidViewModel(application) {
    private val repository = (application as FolioApplication).repository
    private val aiService = FolioAiService()
    private val readAloudManager = ReadAloudManager(application)

    private val _filterState = MutableStateFlow(LibraryFilterState())
    val filterState: StateFlow<LibraryFilterState> = _filterState.asStateFlow()

    private val _viewerState = MutableStateFlow<ViewerState>(ViewerState.Idle)
    val viewerState: StateFlow<ViewerState> = _viewerState.asStateFlow()

    private val _openTabs = MutableStateFlow<List<OpenDocumentTab>>(emptyList())
    val openTabs: StateFlow<List<OpenDocumentTab>> = _openTabs.asStateFlow()

    private val _splitSecondarySession = MutableStateFlow<DocumentSession?>(null)
    val splitSecondarySession: StateFlow<DocumentSession?> = _splitSecondarySession.asStateFlow()

    private val _activeAnnotations = MutableStateFlow<List<AnnotationEntity>>(emptyList())
    val activeAnnotations: StateFlow<List<AnnotationEntity>> = _activeAnnotations.asStateFlow()
    private var annotationObserveJob: Job? = null
    private val undoAnnotationStack = ArrayDeque<AnnotationEntity>()
    private val redoAnnotationStack = ArrayDeque<AnnotationEntity>()

    private val _canUndoAnnotation = MutableStateFlow(false)
    val canUndoAnnotation: StateFlow<Boolean> = _canUndoAnnotation.asStateFlow()
    private val _canRedoAnnotation = MutableStateFlow(false)
    val canRedoAnnotation: StateFlow<Boolean> = _canRedoAnnotation.asStateFlow()

    private val _aiState = MutableStateFlow(AiSheetState())
    val aiState: StateFlow<AiSheetState> = _aiState.asStateFlow()
    private var activeAiJob: Job? = null

    val readAloudState: StateFlow<ReadAloudState> = readAloudManager.state

    private val _globalSearchResults = MutableStateFlow<List<Pair<DocumentRecordEntity, String>>>(emptyList())
    val globalSearchResults: StateFlow<List<Pair<DocumentRecordEntity, String>>> = _globalSearchResults.asStateFlow()
    private val _isGlobalSearching = MutableStateFlow(false)
    val isGlobalSearching: StateFlow<Boolean> = _isGlobalSearching.asStateFlow()

    private val _duplicateGroups = MutableStateFlow<Map<String, List<DocumentRecordEntity>>>(emptyMap())
    val duplicateGroups: StateFlow<Map<String, List<DocumentRecordEntity>>> = _duplicateGroups.asStateFlow()

    private val _selectedInfoRecord = MutableStateFlow<DocumentRecordEntity?>(null)
    val selectedInfoRecord: StateFlow<DocumentRecordEntity?> = _selectedInfoRecord.asStateFlow()

    private val _snackbarEvents = MutableSharedFlow<String>()
    val snackbarEvents = _snackbarEvents.asSharedFlow()

    var pendingExportBytes: ByteArray? = null
    var pendingExportName: String = "export.bin"

    val userSettings: StateFlow<UserSettings> = repository.userSettings.stateIn(
        viewModelScope, SharingStarted.WhileSubscribed(5000), UserSettings()
    )

    val allDocuments: StateFlow<List<DocumentRecordEntity>> = repository.allDocuments.stateIn(
        viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList()
    )

    val recentDocuments: StateFlow<List<DocumentRecordEntity>> = repository.recentDocuments.stateIn(
        viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList()
    )

    val favoriteDocuments: StateFlow<List<DocumentRecordEntity>> = repository.favoriteDocuments.stateIn(
        viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList()
    )

    val allBookmarks: StateFlow<List<BookmarkEntity>> = repository.allBookmarks.stateIn(
        viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList()
    )

    val allFolders: StateFlow<List<FolderEntity>> = repository.allFolders.stateIn(
        viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList()
    )

    val filteredLibraryDocuments: StateFlow<List<DocumentRecordEntity>> =
        combine(allDocuments, _filterState) { docs, filter ->
            docs.filter { doc ->
                val matchesQuery = filter.query.isBlank() ||
                    doc.displayName.contains(filter.query, ignoreCase = true) ||
                    doc.extension.contains(filter.query, ignoreCase = true) ||
                    doc.folderName.contains(filter.query, ignoreCase = true)
                val matchesCat = filter.selectedCategory == null ||
                    doc.category == filter.selectedCategory.name
                val matchesFolder = filter.selectedFolder == null ||
                    doc.folderName.equals(filter.selectedFolder, ignoreCase = true)
                matchesQuery && matchesCat && matchesFolder
            }.let { filtered ->
                when (filter.sortOption) {
                    LibrarySortOption.RECENT -> filtered.sortedByDescending { maxOf(it.lastOpenedAt, it.addedAt) }
                    LibrarySortOption.NAME_ASC -> filtered.sortedBy { it.displayName.lowercase() }
                    LibrarySortOption.NAME_DESC -> filtered.sortedByDescending { it.displayName.lowercase() }
                    LibrarySortOption.DATE_DESC -> filtered.sortedByDescending { it.addedAt }
                    LibrarySortOption.SIZE_DESC -> filtered.sortedByDescending { it.sizeBytes }
                }
            }
        }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    init {
        viewModelScope.launch {
            repository.seedSamplesIfNeeded()
        }
    }

    fun updateSearchQuery(q: String) {
        _filterState.update { it.copy(query = q) }
    }

    fun selectCategory(category: DocumentCategory?) {
        _filterState.update { it.copy(selectedCategory = category) }
    }

    fun selectFolder(folderName: String?) {
        _filterState.update { it.copy(selectedFolder = folderName) }
    }

    fun setSortOption(option: LibrarySortOption) {
        _filterState.update { it.copy(sortOption = option) }
    }

    fun toggleLibraryGridView() {
        _filterState.update { it.copy(isGridView = !it.isGridView) }
    }

    fun createFolder(name: String) {
        viewModelScope.launch {
            repository.createFolder(name)
            _snackbarEvents.emit("Folder \"$name\" created")
        }
    }

    fun deleteFolder(folder: FolderEntity) {
        viewModelScope.launch {
            repository.deleteFolder(folder)
            if (_filterState.value.selectedFolder == folder.name) {
                selectFolder(null)
            }
            _snackbarEvents.emit("Folder removed; files moved to General")
        }
    }

    fun renameDocument(record: DocumentRecordEntity, newName: String) {
        viewModelScope.launch {
            repository.renameDocument(record.id, newName)
            _snackbarEvents.emit("Renamed to $newName")
        }
    }

    fun duplicateDocument(record: DocumentRecordEntity) {
        viewModelScope.launch {
            val copy = repository.duplicateDocument(record)
            _snackbarEvents.emit(if (copy != null) "Created ${copy.displayName}" else "Unable to duplicate document")
        }
    }

    fun moveDocumentToFolder(record: DocumentRecordEntity, folderName: String) {
        viewModelScope.launch {
            repository.moveToFolder(record.id, folderName)
            _snackbarEvents.emit("Moved to $folderName")
        }
    }

    fun batchDeleteDocuments(ids: List<String>) {
        viewModelScope.launch {
            repository.batchDelete(ids)
            _snackbarEvents.emit("Deleted ${ids.size} document(s)")
        }
    }

    fun batchMoveDocuments(ids: List<String>, folderName: String) {
        viewModelScope.launch {
            repository.batchMoveToFolder(ids, folderName)
            _snackbarEvents.emit("Moved ${ids.size} document(s) to $folderName")
        }
    }

    fun runGlobalSearch(query: String) {
        viewModelScope.launch {
            _isGlobalSearching.value = true
            _globalSearchResults.value = repository.searchAcrossLibrary(query)
            _isGlobalSearching.value = false
        }
    }

    fun scanDuplicates() {
        viewModelScope.launch {
            val groups = repository.findDuplicateDocuments()
            _duplicateGroups.value = groups
            if (groups.isEmpty()) {
                _snackbarEvents.emit("No duplicate documents detected")
            } else {
                _snackbarEvents.emit("Found ${groups.size} duplicate group(s)")
            }
        }
    }

    fun importImagesAsPdf(uris: List<Uri>, onOpenViewer: () -> Unit) {
        if (uris.isEmpty()) return
        viewModelScope.launch {
            val ctx = getApplication<Application>()
            val bitmaps = uris.mapNotNull { uri ->
                runCatching {
                    ctx.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it) }
                }.getOrNull()
            }
            val bytes = PdfToolsEngine.imagesToPdf(bitmaps)
            bitmaps.forEach { it.recycle() }
            if (bytes != null) {
                val entity = repository.importGeneratedDocument(
                    fileName = "Scanned_Images_${System.currentTimeMillis() % 10000}.pdf",
                    mimeType = "application/pdf",
                    bytes = bytes,
                    folderName = "Generated"
                )
                openRecord(entity, onNavigateToViewer = onOpenViewer)
            } else {
                _snackbarEvents.emit("Failed to convert selected images to PDF")
            }
        }
    }

    fun importAndOpenUris(uris: List<Uri>, openFirst: Boolean = true, onOpenViewer: () -> Unit) {
        if (uris.isEmpty()) return
        viewModelScope.launch {
            var firstRecord: DocumentRecordEntity? = null
            uris.forEachIndexed { idx, uri ->
                val rec = repository.importUri(uri, openImmediately = openFirst && idx == 0)
                if (idx == 0) firstRecord = rec
            }
            if (openFirst && firstRecord != null) {
                openRecord(firstRecord!!, initialPage = null, onNavigateToViewer = onOpenViewer)
            } else {
                _snackbarEvents.emit("Imported ${uris.size} document(s) to Folio library")
            }
        }
    }

    fun openRecordById(id: String, targetPage: Int? = null, onNavigateToViewer: () -> Unit) {
        viewModelScope.launch {
            val rec = repository.getDocumentById(id)
            if (rec != null) {
                openRecord(rec, initialPage = targetPage, onNavigateToViewer = onNavigateToViewer)
            } else {
                _snackbarEvents.emit("Document record not found")
            }
        }
    }

    fun openRecord(
        record: DocumentRecordEntity,
        initialPage: Int? = null,
        password: String? = null,
        onNavigateToViewer: () -> Unit
    ) {
        readAloudManager.stop()
        _viewerState.value = ViewerState.Loading(record.displayName)
        onNavigateToViewer()

        viewModelScope.launch {
            val existingTab = _openTabs.value.firstOrNull { it.id == record.id && it.session != null }
            if (existingTab?.session != null && password == null) {
                val safePage = (initialPage ?: existingTab.currentPage).coerceIn(0, (existingTab.session.metadata.pageCount - 1).coerceAtLeast(0))
                _viewerState.value = ViewerState.Ready(
                    session = existingTab.session,
                    record = existingTab.record ?: record,
                    currentPage = safePage
                )
                observeAnnotations(record.id)
                resetAiForDocument()
                return@launch
            }
            val result = repository.openDocument(record, password)
            handleOpenResult(result, record = record, transientSource = null, initialPage = initialPage ?: record.currentPage)
        }
    }

    fun switchToTab(tab: OpenDocumentTab) {
        if (tab.session != null) {
            readAloudManager.stop()
            _viewerState.value = ViewerState.Ready(
                session = tab.session,
                record = tab.record,
                currentPage = tab.currentPage
            )
            observeAnnotations(tab.id)
            resetAiForDocument()
        } else if (tab.record != null) {
            openRecord(tab.record, initialPage = tab.currentPage) {}
        }
    }

    fun closeTab(tabId: String) {
        val currentList = _openTabs.value
        val toClose = currentList.firstOrNull { it.id == tabId } ?: return
        toClose.session?.close()
        val remaining = currentList.filterNot { it.id == tabId }
        _openTabs.value = remaining
        val activeId = (_viewerState.value as? ViewerState.Ready)?.let { it.record?.id ?: it.session.source.id }
        if (activeId == tabId) {
            val next = remaining.lastOrNull()
            if (next != null) switchToTab(next) else _viewerState.value = ViewerState.Idle
        }
    }

    fun openSecondaryCompareDocument(record: DocumentRecordEntity) {
        viewModelScope.launch {
            _splitSecondarySession.value?.close()
            val result = repository.openDocument(record)
            if (result is DocumentOpenResult.Success) {
                _splitSecondarySession.value = result.session
            } else {
                _snackbarEvents.emit("Unable to open ${record.displayName} for side-by-side compare")
            }
        }
    }

    fun closeSecondaryCompare() {
        _splitSecondarySession.value?.close()
        _splitSecondarySession.value = null
    }

    fun openArchiveEntry(entryName: String, bytes: ByteArray, onNavigateToViewer: () -> Unit) {
        val childSource = repository.safService.createTempArchiveChildSource(entryName, bytes)
        _viewerState.value = ViewerState.Loading(childSource.displayName)
        onNavigateToViewer()
        viewModelScope.launch {
            val result = repository.openTransientSource(childSource, null)
            handleOpenResult(result, record = null, transientSource = childSource, initialPage = 0)
        }
    }

    fun submitPassword(password: String) {
        val current = _viewerState.value as? ViewerState.PasswordPrompt ?: return
        _viewerState.value = ViewerState.Loading(current.record?.displayName ?: current.transientSource?.displayName ?: "Document")
        viewModelScope.launch {
            val result = when {
                current.record != null -> repository.openDocument(current.record, password)
                current.transientSource != null -> repository.openTransientSource(current.transientSource, password)
                else -> DocumentOpenResult.Error("No document source available")
            }
            handleOpenResult(result, current.record, current.transientSource, current.record?.currentPage ?: 0)
        }
    }

    private fun handleOpenResult(
        result: DocumentOpenResult,
        record: DocumentRecordEntity?,
        transientSource: DocumentSource?,
        initialPage: Int
    ) {
        when (result) {
            is DocumentOpenResult.Success -> {
                val totalPages = result.session.metadata.pageCount.coerceAtLeast(1)
                val safePage = initialPage.coerceIn(0, totalPages - 1)
                val tabId = record?.id ?: result.session.source.id
                val tab = OpenDocumentTab(
                    id = tabId,
                    title = result.session.metadata.title ?: result.session.source.displayName,
                    formatExt = result.session.source.extension.uppercase(),
                    record = record,
                    session = result.session,
                    currentPage = safePage
                )
                val existing = _openTabs.value.toMutableList()
                val idx = existing.indexOfFirst { it.id == tabId }
                if (idx >= 0) {
                    existing[idx].session?.takeIf { it !== result.session }?.close()
                    existing[idx] = tab
                } else {
                    if (existing.size >= 5) {
                        existing.removeAt(0).session?.close()
                    }
                    existing.add(tab)
                }
                _openTabs.value = existing
                _viewerState.value = ViewerState.Ready(
                    session = result.session,
                    record = record,
                    currentPage = safePage
                )
                observeAnnotations(tabId)
                resetAiForDocument()
            }
            is DocumentOpenResult.PasswordRequired -> {
                _viewerState.value = ViewerState.PasswordPrompt(
                    record = record,
                    transientSource = transientSource,
                    message = result.message
                )
            }
            is DocumentOpenResult.Error -> {
                val fmt = result.unsupportedFormat ?: record?.let { DocumentFormat.fromId(it.formatId) }
                    ?: transientSource?.format ?: DocumentFormat.UNKNOWN
                _viewerState.value = ViewerState.UnsupportedOrError(
                    title = record?.displayName ?: transientSource?.displayName ?: "Document",
                    message = result.message,
                    format = fmt,
                    record = record,
                    source = transientSource
                )
            }
        }
    }

    private fun observeAnnotations(docId: String) {
        annotationObserveJob?.cancel()
        undoAnnotationStack.clear()
        redoAnnotationStack.clear()
        _canUndoAnnotation.value = false
        _canRedoAnnotation.value = false
        annotationObserveJob = viewModelScope.launch {
            repository.observeAnnotationsForDocument(docId).collect { list ->
                _activeAnnotations.value = list
            }
        }
    }

    fun addAnnotation(ann: AnnotationEntity) {
        viewModelScope.launch {
            val newId = repository.saveAnnotation(ann)
            undoAnnotationStack.addLast(ann.copy(id = newId))
            redoAnnotationStack.clear()
            updateUndoRedoFlags()
        }
    }

    fun deleteAnnotation(annotationId: Long) {
        viewModelScope.launch {
            repository.deleteAnnotation(annotationId)
        }
    }

    fun undoAnnotation() {
        val last = undoAnnotationStack.removeLastOrNull() ?: return
        viewModelScope.launch {
            repository.deleteAnnotation(last.id)
            redoAnnotationStack.addLast(last)
            updateUndoRedoFlags()
        }
    }

    fun redoAnnotation() {
        val restored = redoAnnotationStack.removeLastOrNull() ?: return
        viewModelScope.launch {
            val newId = repository.saveAnnotation(restored.copy(id = 0))
            undoAnnotationStack.addLast(restored.copy(id = newId))
            updateUndoRedoFlags()
        }
    }

    fun clearAnnotationsForCurrentDoc() {
        val ready = _viewerState.value as? ViewerState.Ready ?: return
        val docId = ready.record?.id ?: ready.session.source.id
        viewModelScope.launch {
            repository.clearAnnotationsForDocument(docId)
            undoAnnotationStack.clear()
            redoAnnotationStack.clear()
            updateUndoRedoFlags()
            _snackbarEvents.emit("Annotations cleared")
        }
    }

    private fun updateUndoRedoFlags() {
        _canUndoAnnotation.value = undoAnnotationStack.isNotEmpty()
        _canRedoAnnotation.value = redoAnnotationStack.isNotEmpty()
    }

    fun setCurrentViewerPage(page: Int) {
        val ready = _viewerState.value as? ViewerState.Ready ?: return
        val total = ready.session.metadata.pageCount.coerceAtLeast(1)
        val clamped = page.coerceIn(0, total - 1)
        if (clamped == ready.currentPage) return
        _viewerState.value = ready.copy(currentPage = clamped)
        val activeId = ready.record?.id ?: ready.session.source.id
        _openTabs.update { list -> list.map { if (it.id == activeId) it.copy(currentPage = clamped) else it } }
        ready.record?.let { rec ->
            viewModelScope.launch {
                repository.updateReadingState(rec.id, clamped, total)
            }
        }
    }

    fun searchInsideDocument(query: String) {
        val ready = _viewerState.value as? ViewerState.Ready ?: return
        val hits = if (query.isBlank()) emptyList() else ready.session.search(query)
        _viewerState.value = ready.copy(searchQuery = query, searchHits = hits, activeHitIndex = 0)
    }

    fun jumpToNextSearchHit() {
        val ready = _viewerState.value as? ViewerState.Ready ?: return
        if (ready.searchHits.isEmpty()) return
        val nextIdx = (ready.activeHitIndex + 1) % ready.searchHits.size
        _viewerState.value = ready.copy(activeHitIndex = nextIdx)
        setCurrentViewerPage(ready.searchHits[nextIdx].sectionIndex)
    }

    fun jumpToPrevSearchHit() {
        val ready = _viewerState.value as? ViewerState.Ready ?: return
        if (ready.searchHits.isEmpty()) return
        val prevIdx = if (ready.activeHitIndex <= 0) ready.searchHits.lastIndex else ready.activeHitIndex - 1
        _viewerState.value = ready.copy(activeHitIndex = prevIdx)
        setCurrentViewerPage(ready.searchHits[prevIdx].sectionIndex)
    }

    // Read Aloud (TTS)
    fun toggleReadAloudCurrentPage() {
        if (readAloudManager.state.value.isSpeaking) {
            readAloudManager.stop()
            return
        }
        val ready = _viewerState.value as? ViewerState.Ready ?: return
        val text = when (val c = ready.session.content) {
            is DocumentContent.PdfContent -> c.pageTexts.getOrElse(ready.currentPage) { "" }
            is DocumentContent.EbookContent -> c.chapters.getOrNull(ready.currentPage)?.plainText.orEmpty()
            is DocumentContent.PresentationContent -> c.slides.getOrNull(ready.currentPage)?.let { s ->
                (s.elements.map { it.text } + s.notes).joinToString(". ")
            }.orEmpty()
            else -> ready.session.extractPlainText(6000)
        }
        if (text.isBlank()) {
            showMessage("No readable text on this page. Try AI OCR for scanned pages.")
            return
        }
        readAloudManager.speak(text)
    }

    fun setReadAloudRate(rate: Float) = readAloudManager.setRate(rate)
    fun stopReadAloud() = readAloudManager.stop()

    // AI Assistant (Firebase AI Logic)
    private fun resetAiForDocument() {
        activeAiJob?.cancel()
        _aiState.value = AiSheetState()
    }

    fun runAiAction(action: AiDocumentAction, targetLanguage: String = "Swahili") {
        val ready = _viewerState.value as? ViewerState.Ready ?: return
        val title = ready.session.metadata.title ?: ready.session.source.displayName
        val docText = ready.session.extractPlainText(22_000)
        if (docText.isBlank()) {
            _aiState.update {
                it.copy(
                    isLoading = false,
                    lastAction = action,
                    errorMessage = "No embedded text found. Try AI OCR on this page first."
                )
            }
            return
        }
        activeAiJob?.cancel()
        if (action == AiDocumentAction.FLASHCARDS) {
            activeAiJob = viewModelScope.launch {
                _aiState.update { it.copy(isLoading = true, lastAction = action, errorMessage = null) }
                try {
                    val cards = aiService.generateFlashcards(title, docText)
                    _aiState.update { it.copy(isLoading = false, flashcards = cards, errorMessage = null) }
                } catch (ce: CancellationException) {
                    throw ce
                } catch (t: Throwable) {
                    Log.e("FolioViewModel", "Flashcard AI action failed", t)
                    _aiState.update { it.copy(isLoading = false, errorMessage = aiService.readableError(t)) }
                }
            }
            return
        }
        activeAiJob = viewModelScope.launch {
            _aiState.update {
                it.copy(
                    isLoading = true,
                    lastAction = action,
                    streamingTitle = action.label,
                    streamingOutput = "",
                    errorMessage = null
                )
            }
            try {
                aiService.streamAction(action, title, docText, targetLanguage).collect { chunk ->
                    _aiState.update { it.copy(streamingOutput = it.streamingOutput + chunk) }
                }
                _aiState.update { it.copy(isLoading = false) }
            } catch (ce: CancellationException) {
                throw ce
            } catch (t: Throwable) {
                Log.e("FolioViewModel", "AI action $action failed", t)
                _aiState.update { it.copy(isLoading = false, errorMessage = aiService.readableError(t)) }
            }
        }
    }

    fun sendAiQuestion(question: String) {
        val ready = _viewerState.value as? ViewerState.Ready ?: return
        val trimmed = question.trim()
        if (trimmed.isEmpty()) return
        val title = ready.session.metadata.title ?: ready.session.source.displayName
        val docText = ready.session.extractPlainText(20_000)
        if (docText.isBlank()) {
            _aiState.update {
                it.copy(
                    isLoading = false,
                    chatMessages = it.chatMessages +
                        AiChatMessage(isUser = true, text = trimmed) +
                        AiChatMessage(
                            isUser = false,
                            text = "No embedded text was found in this document. Run AI OCR on a scanned page from Quick Tools first.",
                            isError = true
                        )
                )
            }
            return
        }
        val history = _aiState.value.chatMessages
        _aiState.update {
            it.copy(
                isLoading = true,
                errorMessage = null,
                chatMessages = it.chatMessages +
                    AiChatMessage(isUser = true, text = trimmed) +
                    AiChatMessage(isUser = false, text = "")
            )
        }
        activeAiJob?.cancel()
        activeAiJob = viewModelScope.launch {
            try {
                aiService.streamDocumentChat(title, docText, history, trimmed).collect { chunk ->
                    _aiState.update { st ->
                        val updated = st.chatMessages.toMutableList()
                        val lastIdx = updated.lastIndex
                        if (lastIdx >= 0 && !updated[lastIdx].isUser) {
                            updated[lastIdx] = updated[lastIdx].copy(text = updated[lastIdx].text + chunk)
                        }
                        st.copy(chatMessages = updated)
                    }
                }
                _aiState.update { it.copy(isLoading = false) }
            } catch (ce: CancellationException) {
                throw ce
            } catch (t: Throwable) {
                Log.e("FolioViewModel", "AI chat failed", t)
                val err = aiService.readableError(t)
                _aiState.update { st ->
                    val updated = st.chatMessages.toMutableList()
                    if (updated.isNotEmpty() && !updated.last().isUser && updated.last().text.isBlank()) {
                        updated[updated.lastIndex] = AiChatMessage(isUser = false, text = err, isError = true)
                    } else {
                        updated.add(AiChatMessage(isUser = false, text = err, isError = true))
                    }
                    st.copy(isLoading = false, chatMessages = updated)
                }
            }
        }
    }

    fun runAiOcrCurrentPage() {
        val ready = _viewerState.value as? ViewerState.Ready ?: return
        val label = "${ready.session.source.displayName} (Page ${ready.currentPage + 1})"
        activeAiJob?.cancel()
        activeAiJob = viewModelScope.launch {
            _aiState.update {
                it.copy(
                    isLoading = true,
                    lastAction = null,
                    streamingTitle = "AI OCR • Page ${ready.currentPage + 1}",
                    streamingOutput = "",
                    errorMessage = null
                )
            }
            val bmp = when (val c = ready.session.content) {
                is DocumentContent.PdfContent -> c.renderPage(ready.currentPage, 1280, 0)
                is DocumentContent.ImageContent -> c.pages.getOrNull(ready.currentPage)?.bitmap
                else -> null
            }
            if (bmp == null) {
                _aiState.update { it.copy(isLoading = false, errorMessage = "No visual page available for OCR.") }
                return@launch
            }
            try {
                aiService.streamOcrBitmap(bmp, label).collect { chunk ->
                    _aiState.update { it.copy(streamingOutput = it.streamingOutput + chunk) }
                }
                _aiState.update { it.copy(isLoading = false) }
            } catch (ce: CancellationException) {
                throw ce
            } catch (t: Throwable) {
                Log.e("FolioViewModel", "AI OCR failed", t)
                _aiState.update { it.copy(isLoading = false, errorMessage = aiService.readableError(t)) }
            }
        }
    }

    fun compareWithDocumentAi(other: DocumentRecordEntity) {
        val ready = _viewerState.value as? ViewerState.Ready ?: return
        val titleA = ready.session.source.displayName
        val textA = ready.session.extractPlainText(10_000)
        activeAiJob?.cancel()
        activeAiJob = viewModelScope.launch {
            _aiState.update {
                it.copy(
                    isLoading = true,
                    lastAction = null,
                    streamingTitle = "Compare vs ${other.displayName}",
                    streamingOutput = "",
                    errorMessage = null
                )
            }
            val openOther = repository.openDocument(other)
            if (openOther !is DocumentOpenResult.Success) {
                _aiState.update { it.copy(isLoading = false, errorMessage = "Could not extract text from ${other.displayName}") }
                return@launch
            }
            val textB = openOther.session.extractPlainText(10_000)
            openOther.session.close()
            try {
                aiService.streamCompareDocuments(titleA, textA, other.displayName, textB).collect { chunk ->
                    _aiState.update { it.copy(streamingOutput = it.streamingOutput + chunk) }
                }
                _aiState.update { it.copy(isLoading = false) }
            } catch (ce: CancellationException) {
                throw ce
            } catch (t: Throwable) {
                Log.e("FolioViewModel", "AI compare failed", t)
                _aiState.update { it.copy(isLoading = false, errorMessage = aiService.readableError(t)) }
            }
        }
    }

    fun clearAiChat() {
        _aiState.update { it.copy(chatMessages = emptyList()) }
    }

    // PDF Studio & Conversions
    fun exportActiveAsText(onRequestSave: (String, ByteArray) -> Unit) {
        val ready = _viewerState.value as? ViewerState.Ready ?: return
        viewModelScope.launch {
            val txt = PdfToolsEngine.exportPdfToText(ready.session)
            val name = ready.session.source.displayName.substringBeforeLast('.') + ".txt"
            onRequestSave(name, txt.toByteArray(Charsets.UTF_8))
        }
    }

    fun exportActiveAsHtml(onRequestSave: (String, ByteArray) -> Unit) {
        val ready = _viewerState.value as? ViewerState.Ready ?: return
        viewModelScope.launch {
            val html = PdfToolsEngine.exportPdfToHtml(ready.session)
            val name = ready.session.source.displayName.substringBeforeLast('.') + ".html"
            onRequestSave(name, html.toByteArray(Charsets.UTF_8))
        }
    }

    fun exportActivePagePng(onRequestSave: (String, ByteArray) -> Unit) {
        val ready = _viewerState.value as? ViewerState.Ready ?: return
        viewModelScope.launch {
            val png = PdfToolsEngine.exportPageAsPng(ready.session, ready.currentPage)
            if (png != null) {
                val name = ready.session.source.displayName.substringBeforeLast('.') + "_p${ready.currentPage + 1}.png"
                onRequestSave(name, png)
            } else {
                _snackbarEvents.emit("Failed to export page image")
            }
        }
    }

    fun convertActiveToPdf(onRequestSave: (String, ByteArray) -> Unit) {
        val ready = _viewerState.value as? ViewerState.Ready ?: return
        viewModelScope.launch {
            val title = ready.session.metadata.title ?: ready.session.source.displayName
            val pdfBytes = PdfToolsEngine.textDocumentToPdf(title, ready.session.extractPlainText(120_000))
            val name = ready.session.source.displayName.substringBeforeLast('.') + ".pdf"
            onRequestSave(name, pdfBytes)
        }
    }

    fun exportAnnotatedPdf(onRequestSave: (String, ByteArray) -> Unit) {
        val ready = _viewerState.value as? ViewerState.Ready ?: return
        viewModelScope.launch {
            val pdfBytes = PdfToolsEngine.exportAnnotatedPdf(ready.session, _activeAnnotations.value)
            if (pdfBytes != null) {
                val name = ready.session.source.displayName.substringBeforeLast('.') + "_annotated.pdf"
                onRequestSave(name, pdfBytes)
            } else {
                _snackbarEvents.emit("Failed to export annotated PDF")
            }
        }
    }

    fun rotateAndSavePdf(degrees: Int, onRequestSave: (String, ByteArray) -> Unit) {
        val ready = _viewerState.value as? ViewerState.Ready ?: return
        viewModelScope.launch {
            val bytes = PdfToolsEngine.rotatePdfPages(getApplication(), ready.session.source, degrees)
            if (bytes != null) {
                val name = ready.session.source.displayName.substringBeforeLast('.') + "_rotated.pdf"
                onRequestSave(name, bytes)
            } else {
                _snackbarEvents.emit("Unable to rotate PDF")
            }
        }
    }

    fun compressAndSavePdf(onRequestSave: (String, ByteArray) -> Unit) {
        val ready = _viewerState.value as? ViewerState.Ready ?: return
        viewModelScope.launch {
            val bytes = PdfToolsEngine.compressPdf(getApplication(), ready.session.source)
            if (bytes != null) {
                val name = ready.session.source.displayName.substringBeforeLast('.') + "_compressed.pdf"
                onRequestSave(name, bytes)
            } else {
                _snackbarEvents.emit("Unable to compress PDF")
            }
        }
    }

    fun extractPdfPages(rangeSpec: String, onRequestSave: (String, ByteArray) -> Unit) {
        val ready = _viewerState.value as? ViewerState.Ready ?: return
        val maxPages = ready.session.metadata.pageCount
        val indices = parsePageRangeSpec(rangeSpec, maxPages)
        if (indices.isEmpty()) {
            showMessage("Enter a valid page range (e.g. 1-2, 4)")
            return
        }
        viewModelScope.launch {
            val bytes = PdfToolsEngine.splitOrExtractPages(getApplication(), ready.session.source, indices)
            if (bytes != null) {
                val name = ready.session.source.displayName.substringBeforeLast('.') + "_extracted.pdf"
                onRequestSave(name, bytes)
            } else {
                _snackbarEvents.emit("Unable to extract selected pages")
            }
        }
    }

    fun mergeWithOtherPdfs(otherDocs: List<DocumentRecordEntity>, onRequestSave: (String, ByteArray) -> Unit) {
        val ready = _viewerState.value as? ViewerState.Ready ?: return
        viewModelScope.launch {
            val sources = listOf(ready.session.source) + otherDocs.map { repository.toDocumentSource(it) }
            val bytes = PdfToolsEngine.mergePdfs(getApplication(), sources)
            if (bytes != null) {
                val name = "Merged_${System.currentTimeMillis() % 10000}.pdf"
                onRequestSave(name, bytes)
            } else {
                _snackbarEvents.emit("Failed to merge PDFs")
            }
        }
    }

    fun applyWatermarkAndSave(watermarkText: String, addPageNumbers: Boolean, onRequestSave: (String, ByteArray) -> Unit) {
        val ready = _viewerState.value as? ViewerState.Ready ?: return
        viewModelScope.launch {
            val bytes = PdfToolsEngine.addWatermarkAndPageNumbers(
                getApplication(),
                ready.session.source,
                watermarkText,
                addPageNumbers
            )
            if (bytes != null) {
                val name = ready.session.source.displayName.substringBeforeLast('.') + "_marked.pdf"
                onRequestSave(name, bytes)
            } else {
                _snackbarEvents.emit("Failed to apply watermark")
            }
        }
    }

    private fun parsePageRangeSpec(spec: String, maxPages: Int): List<Int> {
        val out = mutableListOf<Int>()
        for (part in spec.split(',', ';')) {
            val trimmed = part.trim()
            if (trimmed.contains('-')) {
                val bounds = trimmed.split('-')
                val s = bounds.getOrNull(0)?.trim()?.toIntOrNull() ?: continue
                val e = bounds.getOrNull(1)?.trim()?.toIntOrNull() ?: continue
                if (s <= e) {
                    for (p in s..e) if (p in 1..maxPages) out.add(p - 1)
                } else {
                    for (p in s downTo e) if (p in 1..maxPages) out.add(p - 1)
                }
            } else {
                val p = trimmed.toIntOrNull()
                if (p != null && p in 1..maxPages) out.add(p - 1)
            }
        }
        return out
    }

    fun toggleFullScreen() {
        val ready = _viewerState.value as? ViewerState.Ready ?: return
        _viewerState.value = ready.copy(isFullScreen = !ready.isFullScreen)
    }

    fun closeActiveSession() {
        readAloudManager.stop()
        _openTabs.value.forEach { it.session?.close() }
        _openTabs.value = emptyList()
        closeSecondaryCompare()
        _viewerState.value = ViewerState.Idle
    }

    fun toggleFavorite(record: DocumentRecordEntity) {
        viewModelScope.launch {
            repository.toggleFavorite(record.id, record.isFavorite)
            val ready = _viewerState.value as? ViewerState.Ready
            if (ready?.record?.id == record.id) {
                _viewerState.value = ready.copy(record = record.copy(isFavorite = !record.isFavorite))
            }
            if (_selectedInfoRecord.value?.id == record.id) {
                _selectedInfoRecord.value = record.copy(isFavorite = !record.isFavorite)
            }
        }
    }

    fun addBookmarkAtCurrentPosition(label: String, note: String = "") {
        val ready = _viewerState.value as? ViewerState.Ready ?: return
        val docId = ready.record?.id ?: ready.session.source.id
        val docName = ready.session.source.displayName
        val page = ready.currentPage
        viewModelScope.launch {
            repository.addBookmark(docId, docName, page, label.ifBlank { "Page ${page + 1}" }, note)
            _snackbarEvents.emit("Bookmark saved at ${label.ifBlank { "Page ${page + 1}" }}")
        }
    }

    fun deleteBookmark(bookmarkId: Long) {
        viewModelScope.launch {
            repository.deleteBookmark(bookmarkId)
        }
    }

    fun removeFromRecent(id: String) {
        viewModelScope.launch {
            repository.removeFromRecent(id)
        }
    }

    fun deleteFromLibrary(id: String) {
        viewModelScope.launch {
            repository.deleteFromLibrary(id)
        }
    }

    fun selectDocumentForInfo(record: DocumentRecordEntity) {
        _selectedInfoRecord.value = record
    }

    fun shareRecord(record: DocumentRecordEntity) {
        val source = repository.toDocumentSource(record)
        if (!repository.safService.shareDocument(source)) {
            viewModelScope.launch { _snackbarEvents.emit("Unable to share this document") }
        }
    }

    fun shareActiveSession() {
        val ready = _viewerState.value as? ViewerState.Ready ?: return
        if (!repository.safService.shareDocument(ready.session.source)) {
            viewModelScope.launch { _snackbarEvents.emit("Unable to share document") }
        }
    }

    fun openExternal(source: DocumentSource) {
        if (!repository.safService.openInExternalApp(source)) {
            viewModelScope.launch { _snackbarEvents.emit("No compatible external app found") }
        }
    }

    fun openRecordExternal(record: DocumentRecordEntity) {
        openExternal(repository.toDocumentSource(record))
    }

    fun printActiveSession(activityContext: Context) {
        val ready = _viewerState.value as? ViewerState.Ready ?: return
        if (!repository.safService.printSession(activityContext, ready.session)) {
            viewModelScope.launch { _snackbarEvents.emit("Printing is not available for this document") }
        }
    }

    fun openCompanyWebsite() {
        repository.safService.openWebsite("https://decankonnect.co.ke")
    }

    fun writePendingExport(uri: Uri) {
        val bytes = pendingExportBytes ?: return
        val name = pendingExportName
        pendingExportBytes = null
        viewModelScope.launch {
            val ok = repository.safService.writeBytesToSafUri(uri, bytes)
            _snackbarEvents.emit(if (ok) "Exported $name" else "Failed to export $name")
        }
    }

    fun showMessage(msg: String) {
        viewModelScope.launch { _snackbarEvents.emit(msg) }
    }

    // Settings mutations
    fun setThemeMode(mode: ThemeMode) = viewModelScope.launch { repository.preferences().setThemeMode(mode) }
    fun setDefaultZoom(zoom: Float) = viewModelScope.launch { repository.preferences().setDefaultZoom(zoom) }
    fun setContinuousScroll(enabled: Boolean) = viewModelScope.launch { repository.preferences().setContinuousScroll(enabled) }
    fun setLineWrapText(enabled: Boolean) = viewModelScope.launch { repository.preferences().setLineWrapText(enabled) }
    fun setShowLineNumbers(enabled: Boolean) = viewModelScope.launch { repository.preferences().setShowLineNumbers(enabled) }
    fun setEpubFontSize(size: Float) = viewModelScope.launch { repository.preferences().setEpubFontSizeSp(size) }
    fun setEpubLineHeight(mult: Float) = viewModelScope.launch { repository.preferences().setEpubLineHeightMultiplier(mult) }
    fun setEpubReaderTheme(theme: EpubReaderTheme) = viewModelScope.launch { repository.preferences().setEpubReaderTheme(theme) }
    fun setEpubPagedMode(paged: Boolean) = viewModelScope.launch { repository.preferences().setEpubPagedMode(paged) }
    fun setHighContrastMode(enabled: Boolean) = viewModelScope.launch { repository.preferences().setHighContrastMode(enabled) }
    fun setDyslexiaFont(enabled: Boolean) = viewModelScope.launch { repository.preferences().setDyslexiaFont(enabled) }
    fun setReaderMarginDp(marginDp: Float) = viewModelScope.launch { repository.preferences().setReaderMarginDp(marginDp) }
    fun setUiScale(scale: Float) = viewModelScope.launch { repository.preferences().setUiScale(scale) }
    fun setPdfPageTheme(theme: PdfPageTheme) = viewModelScope.launch { repository.preferences().setPdfPageTheme(theme) }
    fun setPdfViewMode(mode: PdfViewMode) = viewModelScope.launch { repository.preferences().setPdfViewMode(mode) }
    fun toggleAutoScroll() = viewModelScope.launch {
        repository.preferences().setAutoScrollEnabled(!userSettings.value.autoScrollEnabled)
    }
    fun setAutoScrollSpeed(speed: Float) = viewModelScope.launch { repository.preferences().setAutoScrollSpeed(speed) }
    fun setAutoLockEnabled(enabled: Boolean) = viewModelScope.launch { repository.preferences().setAutoLockEnabled(enabled) }
    fun setSessionLockPin(pin: String) = viewModelScope.launch { repository.preferences().setSessionLockPin(pin) }

    fun clearReadingHistory() = viewModelScope.launch {
        repository.clearReadingHistory()
        _snackbarEvents.emit("Reading history cleared")
    }

    fun clearCachedData() = viewModelScope.launch {
        val bytes = repository.clearCachedData()
        _snackbarEvents.emit("Cleared ${formatByteSize(bytes)} of cached temporary files")
    }

    fun clearAllStoredMetadata() = viewModelScope.launch {
        repository.clearAllMetadata()
        repository.preferences().resetDefaults()
        _snackbarEvents.emit("All stored library metadata and preferences cleared")
    }

    override fun onCleared() {
        readAloudManager.shutdown()
        closeActiveSession()
        super.onCleared()
    }
}

fun formatByteSize(bytes: Long): String {
    if (bytes <= 0) return "0 B"
    val units = arrayOf("B", "KB", "MB", "GB")
    var value = bytes.toDouble()
    var unitIdx = 0
    while (value >= 1024 && unitIdx < units.lastIndex) {
        value /= 1024
        unitIdx++
    }
    return if (unitIdx == 0) "${bytes} B" else String.format("%.1f %s", value, units[unitIdx])
}
