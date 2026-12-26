package com.example.ui.viewer

import androidx.compose.animation.AnimatedContent
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.CompareArrows
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.DocumentScanner
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Style
import androidx.compose.material.icons.filled.Translate
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.example.ai.AiChatMessage
import com.example.ai.AiDocumentAction
import com.example.ai.StudyFlashcard
import com.example.data.local.DocumentRecordEntity

data class AiSheetState(
    val isLoading: Boolean = false,
    val lastAction: AiDocumentAction? = null,
    val streamingTitle: String = "",
    val streamingOutput: String = "",
    val errorMessage: String? = null,
    val chatMessages: List<AiChatMessage> = emptyList(),
    val flashcards: List<StudyFlashcard> = emptyList()
)

private val TRANSLATION_LANGUAGES = listOf(
    "Swahili", "French", "Spanish", "German", "Arabic", "Portuguese", "Chinese", "Hindi", "English"
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AiAssistantSheet(
    documentTitle: String,
    state: AiSheetState,
    canOcrCurrentPage: Boolean,
    otherDocuments: List<DocumentRecordEntity>,
    onRunAction: (AiDocumentAction, String) -> Unit,
    onSendQuestion: (String) -> Unit,
    onRunOcrCurrentPage: () -> Unit,
    onCompareWithDocument: (DocumentRecordEntity) -> Unit,
    onClearChat: () -> Unit,
    onDismiss: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val clipboard = LocalClipboardManager.current
    var activeTab by remember { mutableIntStateOf(0) } // 0 = Tools, 1 = Chat, 2 = Flashcards
    var questionText by remember { mutableStateOf("") }
    var targetLanguage by remember { mutableStateOf("Swahili") }
    var showLangMenu by remember { mutableStateOf(false) }
    var showCompareMenu by remember { mutableStateOf(false) }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surfaceContainerLowest,
        modifier = Modifier.testTag("ai_assistant_sheet")
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .fillMaxHeight(0.84f)
                .padding(horizontal = 16.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(Icons.Filled.AutoAwesome, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                    Column {
                        Text("Folio AI Assistant", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                        Text(
                            documentTitle,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1
                        )
                    }
                }
                IconButton(
                    onClick = onDismiss,
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .testTag("ai_close_btn")
                ) {
                    Icon(Icons.Filled.Close, contentDescription = "Close AI assistant")
                }
            }

            Spacer(Modifier.height(10.dp))
            Row(
                modifier = Modifier.horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                FilterChip(
                    selected = activeTab == 0,
                    onClick = { activeTab = 0 },
                    label = { Text("Quick Tools") },
                    modifier = Modifier.testTag("ai_tab_tools")
                )
                FilterChip(
                    selected = activeTab == 1,
                    onClick = { activeTab = 1 },
                    label = { Text("Ask & Chat") },
                    modifier = Modifier.testTag("ai_tab_chat")
                )
                FilterChip(
                    selected = activeTab == 2,
                    onClick = { activeTab = 2 },
                    label = { Text("Flashcards (${state.flashcards.size})") },
                    leadingIcon = { Icon(Icons.Filled.Style, contentDescription = null, modifier = Modifier.size(16.dp)) },
                    modifier = Modifier.testTag("ai_tab_flashcards")
                )
            }

            Spacer(Modifier.height(10.dp))

            when (activeTab) {
                0 -> {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        AiDocumentAction.entries.forEach { action ->
                            AssistChip(
                                onClick = {
                                    if (action == AiDocumentAction.FLASHCARDS) activeTab = 2
                                    onRunAction(action, targetLanguage)
                                },
                                label = { Text(action.label) },
                                enabled = !state.isLoading,
                                modifier = Modifier.testTag("ai_action_${action.name.lowercase()}")
                            )
                        }
                    }

                    Spacer(Modifier.height(6.dp))
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box {
                            AssistChip(
                                onClick = { showLangMenu = true },
                                label = { Text("Translate: $targetLanguage") },
                                leadingIcon = { Icon(Icons.Filled.Translate, contentDescription = null, modifier = Modifier.size(16.dp)) },
                                modifier = Modifier.testTag("ai_language_chip")
                            )
                            DropdownMenu(expanded = showLangMenu, onDismissRequest = { showLangMenu = false }) {
                                TRANSLATION_LANGUAGES.forEach { lang ->
                                    DropdownMenuItem(
                                        text = { Text(lang) },
                                        onClick = {
                                            targetLanguage = lang
                                            showLangMenu = false
                                        }
                                    )
                                }
                            }
                        }

                        if (canOcrCurrentPage) {
                            AssistChip(
                                onClick = onRunOcrCurrentPage,
                                enabled = !state.isLoading,
                                label = { Text("AI OCR Page") },
                                leadingIcon = { Icon(Icons.Filled.DocumentScanner, contentDescription = null, modifier = Modifier.size(16.dp)) },
                                modifier = Modifier.testTag("ai_ocr_chip")
                            )
                        }

                        if (otherDocuments.isNotEmpty()) {
                            Box {
                                AssistChip(
                                    onClick = { showCompareMenu = true },
                                    enabled = !state.isLoading,
                                    label = { Text("Compare Doc") },
                                    leadingIcon = { Icon(Icons.Filled.CompareArrows, contentDescription = null, modifier = Modifier.size(16.dp)) },
                                    modifier = Modifier.testTag("ai_compare_chip")
                                )
                                DropdownMenu(expanded = showCompareMenu, onDismissRequest = { showCompareMenu = false }) {
                                    otherDocuments.take(10).forEach { doc ->
                                        DropdownMenuItem(
                                            text = { Text(doc.displayName, maxLines = 1) },
                                            onClick = {
                                                showCompareMenu = false
                                                onCompareWithDocument(doc)
                                            }
                                        )
                                    }
                                }
                            }
                        }
                    }

                    Spacer(Modifier.height(10.dp))
                    LazyColumn(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth(),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        if (state.isLoading && state.streamingOutput.isBlank()) {
                            item {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(24.dp),
                                    horizontalArrangement = Arrangement.Center,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp)
                                    Spacer(Modifier.width(12.dp))
                                    Text("Analyzing document with AI…", style = MaterialTheme.typography.bodyMedium)
                                }
                            }
                        }
                        if (!state.errorMessage.isNullOrBlank()) {
                            item {
                                AiErrorBanner(
                                    message = state.errorMessage,
                                    retryEnabled = !state.isLoading && (state.lastAction != null || canOcrCurrentPage),
                                    retryTestTag = "ai_tools_retry_btn",
                                    onRetry = {
                                        val action = state.lastAction
                                        if (action != null) {
                                            onRunAction(action, targetLanguage)
                                        } else if (canOcrCurrentPage) {
                                            onRunOcrCurrentPage()
                                        }
                                    }
                                )
                            }
                        }
                        if (state.streamingOutput.isNotBlank()) {
                            item {
                                Card(
                                    shape = RoundedCornerShape(14.dp),
                                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Column(modifier = Modifier.padding(14.dp)) {
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Text(
                                                state.streamingTitle.ifBlank { "AI Output" },
                                                style = MaterialTheme.typography.titleSmall,
                                                fontWeight = FontWeight.SemiBold,
                                                color = MaterialTheme.colorScheme.primary
                                            )
                                            IconButton(
                                                onClick = { clipboard.setText(AnnotatedString(state.streamingOutput)) },
                                                modifier = Modifier
                                                    .minimumInteractiveComponentSize()
                                                    .testTag("ai_copy_output_btn")
                                            ) {
                                                Icon(Icons.Filled.ContentCopy, contentDescription = "Copy AI result")
                                            }
                                        }
                                        Spacer(Modifier.height(6.dp))
                                        Text(
                                            state.streamingOutput,
                                            style = MaterialTheme.typography.bodyMedium,
                                            color = MaterialTheme.colorScheme.onSurface
                                        )
                                    }
                                }
                            }
                        } else if (!state.isLoading && state.errorMessage == null) {
                            item {
                                Text(
                                    "Pick a tool above to summarize, extract key points, check grammar, translate, run AI OCR on scanned pages, or compare with another library document.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.padding(top = 12.dp)
                                )
                            }
                        }
                    }
                }

                1 -> {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.End
                    ) {
                        if (state.chatMessages.isNotEmpty()) {
                            TextButton(onClick = onClearChat) { Text("Clear chat") }
                        }
                    }
                    LazyColumn(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth(),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        if (state.chatMessages.isEmpty()) {
                            item {
                                Text(
                                    "Ask any question grounded in \"$documentTitle\".",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.padding(16.dp)
                                )
                            }
                        }
                        items(state.chatMessages.size) { index ->
                            val msg = state.chatMessages[index]
                            val isPendingAssistant =
                                !msg.isUser && !msg.isError && msg.text.isBlank() &&
                                    index == state.chatMessages.lastIndex && state.isLoading
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = if (msg.isUser) Arrangement.End else Arrangement.Start
                            ) {
                                Surface(
                                    shape = RoundedCornerShape(14.dp),
                                    color = when {
                                        msg.isError -> MaterialTheme.colorScheme.errorContainer
                                        msg.isUser -> MaterialTheme.colorScheme.primaryContainer
                                        else -> MaterialTheme.colorScheme.surfaceContainerHigh
                                    },
                                    modifier = Modifier.fillMaxWidth(0.88f)
                                ) {
                                    if (isPendingAssistant) {
                                        Row(
                                            modifier = Modifier.padding(12.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                                        ) {
                                            CircularProgressIndicator(
                                                modifier = Modifier.size(16.dp),
                                                strokeWidth = 2.dp
                                            )
                                            Text(
                                                "Thinking…",
                                                style = MaterialTheme.typography.bodyMedium,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }
                                    } else {
                                        Text(
                                            msg.text,
                                            modifier = Modifier.padding(12.dp),
                                            style = MaterialTheme.typography.bodyMedium,
                                            color = when {
                                                msg.isError -> MaterialTheme.colorScheme.onErrorContainer
                                                msg.isUser -> MaterialTheme.colorScheme.onPrimaryContainer
                                                else -> MaterialTheme.colorScheme.onSurface
                                            }
                                        )
                                    }
                                }
                            }
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(bottom = 16.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedTextField(
                            value = questionText,
                            onValueChange = { questionText = it },
                            placeholder = { Text("Ask about this document…") },
                            modifier = Modifier
                                .weight(1f)
                                .testTag("ai_chat_input"),
                            maxLines = 3
                        )
                        IconButton(
                            onClick = {
                                val q = questionText.trim()
                                if (q.isNotEmpty() && !state.isLoading) {
                                    onSendQuestion(q)
                                    questionText = ""
                                }
                            },
                            enabled = questionText.isNotBlank() && !state.isLoading,
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .testTag("ai_chat_send_btn")
                        ) {
                            if (state.isLoading) CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp)
                            else Icon(Icons.AutoMirrored.Filled.Send, contentDescription = "Send question")
                        }
                    }
                }

                2 -> {
                    if (!state.errorMessage.isNullOrBlank()) {
                        AiErrorBanner(
                            message = state.errorMessage,
                            retryEnabled = !state.isLoading,
                            retryTestTag = "ai_flashcards_retry_btn",
                            onRetry = { onRunAction(AiDocumentAction.FLASHCARDS, targetLanguage) }
                        )
                        Spacer(Modifier.height(10.dp))
                    }
                    if (state.isLoading && state.flashcards.isEmpty()) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .weight(1f),
                            contentAlignment = Alignment.Center
                        ) {
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                CircularProgressIndicator()
                                Spacer(Modifier.height(8.dp))
                                Text("Generating study flashcards…")
                            }
                        }
                    } else if (state.flashcards.isEmpty()) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .weight(1f),
                            contentAlignment = Alignment.Center
                        ) {
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                modifier = Modifier.padding(horizontal = 24.dp)
                            ) {
                                Text(
                                    if (state.errorMessage.isNullOrBlank()) {
                                        "No flashcards yet."
                                    } else {
                                        "Could not load flashcards. Tap Retry above or generate again."
                                    },
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    textAlign = TextAlign.Center
                                )
                                Spacer(Modifier.height(8.dp))
                                AssistChip(
                                    onClick = { onRunAction(AiDocumentAction.FLASHCARDS, targetLanguage) },
                                    label = { Text("Generate Flashcards") },
                                    leadingIcon = { Icon(Icons.Filled.AutoAwesome, contentDescription = null) },
                                    modifier = Modifier.testTag("ai_generate_flashcards_btn")
                                )
                            }
                        }
                    } else {
                        LazyColumn(
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxWidth(),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            items(state.flashcards) { card ->
                                var flipped by remember { mutableStateOf(false) }
                                Surface(
                                    shape = RoundedCornerShape(14.dp),
                                    color = if (flipped) MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.surfaceContainerHigh,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(14.dp))
                                        .clickable { flipped = !flipped }
                                        .testTag("ai_flashcard_item")
                                ) {
                                    AnimatedContent(targetState = flipped, label = "flashcardFlip") { isBack ->
                                        Column(modifier = Modifier.padding(16.dp)) {
                                            Text(
                                                if (isBack) "ANSWER" else "QUESTION • TAP TO FLIP",
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.primary,
                                                fontWeight = FontWeight.Bold
                                            )
                                            Spacer(Modifier.height(6.dp))
                                            Text(
                                                if (isBack) card.answer else card.question,
                                                style = MaterialTheme.typography.bodyLarge
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun AiErrorBanner(
    message: String,
    retryEnabled: Boolean,
    retryTestTag: String,
    onRetry: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.errorContainer,
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(
                message,
                modifier = Modifier.weight(1f),
                color = MaterialTheme.colorScheme.onErrorContainer,
                style = MaterialTheme.typography.bodySmall
            )
            if (retryEnabled) {
                TextButton(
                    onClick = onRetry,
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .testTag(retryTestTag)
                ) {
                    Icon(
                        Icons.Filled.Refresh,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp),
                        tint = MaterialTheme.colorScheme.onErrorContainer
                    )
                    Spacer(Modifier.width(4.dp))
                    Text("Retry", color = MaterialTheme.colorScheme.onErrorContainer)
                }
            }
        }
    }
}

