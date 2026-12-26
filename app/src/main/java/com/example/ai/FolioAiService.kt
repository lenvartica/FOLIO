package com.example.ai

import android.graphics.Bitmap
import android.util.Log
import com.google.firebase.Firebase
import com.google.firebase.ai.GenerativeModel
import com.google.firebase.ai.ai
import com.google.firebase.ai.type.GenerativeBackend
import com.google.firebase.ai.type.QuotaExceededException
import com.google.firebase.ai.type.RequestTimeoutException
import com.google.firebase.ai.type.Schema
import com.google.firebase.ai.type.ServerException
import com.google.firebase.ai.type.ThinkingLevel
import com.google.firebase.ai.type.content
import com.google.firebase.ai.type.generationConfig
import com.google.firebase.ai.type.thinkingConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.withTimeout
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

@Serializable
data class StudyFlashcard(
    val question: String,
    val answer: String
)

@Serializable
data class StudyFlashcardDeck(
    val cards: List<StudyFlashcard> = emptyList()
)

enum class AiDocumentAction(val label: String, val shortDesc: String) {
    SUMMARIZE("Summarize", "Clear concise summary"),
    EXECUTIVE_SUMMARY("Executive Summary", "Leadership brief"),
    KEY_POINTS("Key Points", "Bulleted highlights"),
    ACTION_ITEMS("Action Items", "Tasks & next steps"),
    EXPLAIN_SIMPLY("Explain Simply", "Plain-language breakdown"),
    TERMINOLOGY("Key Terms", "Glossary & definitions"),
    GRAMMAR_CHECK("Grammar Check", "Clarity & tone review"),
    REWRITE("Rewrite", "Polish for readability"),
    TRANSLATE("Translate", "Choose target language"),
    STUDY_NOTES("Study Notes", "Structured revision notes"),
    REVISION_QUESTIONS("Quiz Questions", "Practice questions & answers"),
    FLASHCARDS("Flashcards", "Interactive flip deck")
}

data class AiChatMessage(
    val isUser: Boolean,
    val text: String,
    val isError: Boolean = false
)

class FolioAiService {
    companion object {
        private const val TAG = "FolioAiService"
        private const val PRIMARY_MODEL = "gemini-4-hydrogen"
        private const val FALLBACK_MODEL = "gemini-3.5-flash-lite"
        private const val PRIMARY_TIMEOUT_MS = 25_000L
        private const val FALLBACK_TIMEOUT_MS = 35_000L
        private const val MAX_OCR_DIMENSION_PX = 1280

        private val TRANSIENT_HTTP_STATUS_REGEX = Regex("""\b(429|503|504)\b""")
        private val NON_TRANSIENT_HTTP_STATUS_REGEX = Regex("""\b(400|401|403)\b""")
        private val TRANSIENT_SERVER_ERROR_PHRASES = listOf(
            "unavailable",
            "overloaded",
            "high demand",
            "resource exhausted",
            "resource_exhausted",
            "quota",
            "rate limit",
            "too many requests",
            "deadline exceeded"
        )
    }

    private val jsonParser = Json { ignoreUnknownKeys = true; isLenient = true }

    private val primaryModel: GenerativeModel by lazy {
        Firebase.ai(backend = GenerativeBackend.googleAI()).generativeModel(
            modelName = PRIMARY_MODEL,
            generationConfig = generationConfig {
                temperature = 0.35f
                maxOutputTokens = 4096
                thinkingConfig = thinkingConfig { thinkingLevel = ThinkingLevel.LOW }
            }
        )
    }

    private val fallbackModel: GenerativeModel by lazy {
        Firebase.ai(backend = GenerativeBackend.googleAI()).generativeModel(
            modelName = FALLBACK_MODEL,
            generationConfig = generationConfig {
                temperature = 0.35f
                maxOutputTokens = 4096
                thinkingConfig = thinkingConfig { thinkingLevel = ThinkingLevel.MINIMAL }
            }
        )
    }

    private val flashcardSchema = Schema.obj(
        mapOf(
            "cards" to Schema.array(
                Schema.obj(
                    mapOf(
                        "question" to Schema.string("Concise study question from the document"),
                        "answer" to Schema.string("Clear, accurate answer grounded in the document")
                    )
                ),
                description = "List of 6 to 10 flashcards derived strictly from the document"
            )
        )
    )

    private val flashcardModelPrimary: GenerativeModel by lazy {
        Firebase.ai(backend = GenerativeBackend.googleAI()).generativeModel(
            modelName = PRIMARY_MODEL,
            generationConfig = generationConfig {
                responseMimeType = "application/json"
                responseSchema = flashcardSchema
                maxOutputTokens = 4096
                thinkingConfig = thinkingConfig { thinkingLevel = ThinkingLevel.LOW }
            }
        )
    }

    private val flashcardModelFallback: GenerativeModel by lazy {
        Firebase.ai(backend = GenerativeBackend.googleAI()).generativeModel(
            modelName = FALLBACK_MODEL,
            generationConfig = generationConfig {
                responseMimeType = "application/json"
                responseSchema = flashcardSchema
                maxOutputTokens = 4096
                thinkingConfig = thinkingConfig { thinkingLevel = ThinkingLevel.MINIMAL }
            }
        )
    }

    fun streamAction(
        action: AiDocumentAction,
        documentTitle: String,
        documentText: String,
        targetLanguage: String = "Swahili"
    ): Flow<String> {
        val safeText = documentText.take(22_000)
        val prompt = when (action) {
            AiDocumentAction.SUMMARIZE ->
                "Provide a concise, well-structured summary of the document \"$documentTitle\". Ground every point in the text below.\n\nDOCUMENT:\n$safeText"
            AiDocumentAction.EXECUTIVE_SUMMARY ->
                "Write an executive summary of \"$documentTitle\" with sections: Overview, Key Findings, Risks/Considerations, and Recommended Next Steps.\n\nDOCUMENT:\n$safeText"
            AiDocumentAction.KEY_POINTS ->
                "Extract the 7–12 most important key points from \"$documentTitle\" as clear bullet points.\n\nDOCUMENT:\n$safeText"
            AiDocumentAction.ACTION_ITEMS ->
                "Extract concrete action items, deadlines, owners (if stated), and decisions required from \"$documentTitle\".\n\nDOCUMENT:\n$safeText"
            AiDocumentAction.EXPLAIN_SIMPLY ->
                "Explain the content of \"$documentTitle\" in simple, everyday language so a beginner can understand it easily.\n\nDOCUMENT:\n$safeText"
            AiDocumentAction.TERMINOLOGY ->
                "List the specialized terms, acronyms, or key concepts appearing in \"$documentTitle\" with clear definitions grounded in the context.\n\nDOCUMENT:\n$safeText"
            AiDocumentAction.GRAMMAR_CHECK ->
                "Review an excerpt of \"$documentTitle\" for grammar, spelling, clarity, and phrasing improvements. List specific issues and suggested corrections.\n\nDOCUMENT:\n${safeText.take(8000)}"
            AiDocumentAction.REWRITE ->
                "Rewrite the main content of \"$documentTitle\" in polished, crisp, professional prose while preserving all factual details.\n\nDOCUMENT:\n${safeText.take(8000)}"
            AiDocumentAction.TRANSLATE ->
                "Translate the following content from \"$documentTitle\" accurately into $targetLanguage. Preserve headings and formatting.\n\nDOCUMENT:\n${safeText.take(10000)}"
            AiDocumentAction.STUDY_NOTES ->
                "Create organized study notes from \"$documentTitle\" with headings, bullet summaries, definitions, and memory tips.\n\nDOCUMENT:\n$safeText"
            AiDocumentAction.REVISION_QUESTIONS ->
                "Generate 8 insightful revision questions with brief model answers based strictly on \"$documentTitle\".\n\nDOCUMENT:\n$safeText"
            AiDocumentAction.FLASHCARDS ->
                "Generate flashcards for \"$documentTitle\".\n\nDOCUMENT:\n$safeText"
        }
        return streamPrompt(prompt)
    }

    fun streamDocumentChat(
        documentTitle: String,
        documentText: String,
        history: List<AiChatMessage>,
        question: String
    ): Flow<String> {
        val contextExcerpt = documentText.take(20_000)
        val historyBlock = history.filter { !it.isError && it.text.isNotBlank() }.takeLast(8).joinToString("\n") {
            val role = if (it.isUser) "User" else "Assistant"
            "$role: ${it.text.take(800)}"
        }
        val prompt = buildString {
            appendLine("You are reading the document titled \"$documentTitle\".")
            appendLine("Answer the user's question accurately and concisely using the document content below.")
            appendLine("If the document does not contain the answer, say so clearly.")
            appendLine()
            appendLine("DOCUMENT CONTENT:")
            appendLine(contextExcerpt)
            if (historyBlock.isNotBlank()) {
                appendLine()
                appendLine("RECENT CONVERSATION:")
                appendLine(historyBlock)
            }
            appendLine()
            appendLine("USER QUESTION: $question")
        }
        return streamPrompt(prompt)
    }

    fun streamCompareDocuments(
        titleA: String,
        textA: String,
        titleB: String,
        textB: String
    ): Flow<String> {
        val prompt = """
            Compare these two documents side by side.
            Provide sections:
            1. Overview of Differences
            2. Key Similarities
            3. Notable Additions / Omissions
            4. Summary Verdict

            DOCUMENT A ("$titleA"):
            ${textA.take(10_000)}

            DOCUMENT B ("$titleB"):
            ${textB.take(10_000)}
        """.trimIndent()
        return streamPrompt(prompt)
    }

    fun streamOcrBitmap(bitmap: Bitmap, label: String): Flow<String> = flow {
        val scaledBitmap = downscaleIfNeeded(bitmap, MAX_OCR_DIMENSION_PX)
        val ownsScaledCopy = scaledBitmap !== bitmap
        try {
            val promptContent = content {
                image(scaledBitmap)
                text(
                    "Perform accurate OCR on this image from \"$label\". " +
                        "Transcribe all visible text faithfully, preserving paragraphs, headings, lists, and table rows."
                )
            }
            var emittedAny = false
            try {
                withTimeout(PRIMARY_TIMEOUT_MS) {
                    primaryModel.generateContentStream(promptContent).collect { chunk ->
                        val t = chunk.text
                        if (!t.isNullOrEmpty()) {
                            emittedAny = true
                            emit(t)
                        }
                    }
                }
                if (!emittedAny) {
                    throw IllegalStateException("AI returned an empty OCR response. Please try again.")
                }
            } catch (ce: CancellationException) {
                if (ce is TimeoutCancellationException) {
                    currentCoroutineContext().ensureActive()
                    Log.w(TAG, "Primary OCR model timed out for $label; falling back to $FALLBACK_MODEL", ce)
                    streamFallbackOcr(promptContent)
                } else {
                    throw ce
                }
            } catch (t: Throwable) {
                currentCoroutineContext().ensureActive()
                if (!emittedAny && isTransientAiFailure(t)) {
                    Log.w(TAG, "Primary OCR failed transiently for $label; falling back to $FALLBACK_MODEL", t)
                    streamFallbackOcr(promptContent)
                } else {
                    Log.e(TAG, "OCR failed on $PRIMARY_MODEL for $label", t)
                    throw t
                }
            }
        } finally {
            if (ownsScaledCopy && !scaledBitmap.isRecycled) {
                scaledBitmap.recycle()
            }
        }
    }

    private suspend fun kotlinx.coroutines.flow.FlowCollector<String>.streamFallbackOcr(
        promptContent: com.google.firebase.ai.type.Content
    ) {
        var emittedFallback = false
        try {
            withTimeout(FALLBACK_TIMEOUT_MS) {
                fallbackModel.generateContentStream(promptContent).collect { chunk ->
                    val t = chunk.text
                    if (!t.isNullOrEmpty()) {
                        emittedFallback = true
                        emit(t)
                    }
                }
            }
        } catch (t: Throwable) {
            Log.e(TAG, "Fallback OCR failed on $FALLBACK_MODEL", t)
            throw t
        }
        if (!emittedFallback) {
            throw IllegalStateException("AI returned an empty OCR response. Please try again.")
        }
    }

    suspend fun generateFlashcards(documentTitle: String, documentText: String): List<StudyFlashcard> {
        val prompt =
            "Create 6 to 8 concise study flashcards (question & answer) based strictly on \"$documentTitle\".\n\nDOCUMENT:\n${documentText.take(18_000)}"
        val raw = try {
            collectStreamText(flashcardModelPrimary, prompt, PRIMARY_TIMEOUT_MS)
        } catch (ce: CancellationException) {
            if (ce is TimeoutCancellationException) {
                currentCoroutineContext().ensureActive()
                Log.w(TAG, "Primary flashcard model timed out; falling back to $FALLBACK_MODEL", ce)
                collectStreamText(flashcardModelFallback, prompt, FALLBACK_TIMEOUT_MS)
            } else {
                throw ce
            }
        } catch (t: Throwable) {
            currentCoroutineContext().ensureActive()
            if (isTransientAiFailure(t)) {
                Log.w(TAG, "Primary flashcard model failed transiently; falling back to $FALLBACK_MODEL", t)
                collectStreamText(flashcardModelFallback, prompt, FALLBACK_TIMEOUT_MS)
            } else {
                Log.e(TAG, "Flashcard generation failed on $PRIMARY_MODEL", t)
                throw t
            }
        }
        val cleaned = raw.trim()
            .removePrefix("```json")
            .removePrefix("```")
            .removeSuffix("```")
            .trim()
        if (cleaned.isEmpty()) {
            throw IllegalStateException("AI returned an empty flashcard response. Please try again.")
        }
        val deck = try {
            jsonParser.decodeFromString(StudyFlashcardDeck.serializer(), cleaned)
        } catch (t: Throwable) {
            Log.e(TAG, "Failed to parse flashcard JSON", t)
            throw IllegalStateException("Could not parse flashcards from AI response. Please retry.", t)
        }
        if (deck.cards.isEmpty()) {
            throw IllegalStateException("No flashcards could be generated from this document.")
        }
        return deck.cards
    }

    private suspend fun collectStreamText(
        model: GenerativeModel,
        prompt: String,
        timeoutMs: Long
    ): String {
        val buffer = StringBuilder()
        withTimeout(timeoutMs) {
            model.generateContentStream(prompt).collect { chunk ->
                val t = chunk.text
                if (!t.isNullOrEmpty()) {
                    buffer.append(t)
                }
            }
        }
        if (buffer.isEmpty()) {
            throw IllegalStateException("AI returned an empty response. Please try again.")
        }
        return buffer.toString()
    }

    private fun streamPrompt(prompt: String): Flow<String> = flow {
        var emittedAny = false
        try {
            withTimeout(PRIMARY_TIMEOUT_MS) {
                primaryModel.generateContentStream(prompt).collect { chunk ->
                    val t = chunk.text
                    if (!t.isNullOrEmpty()) {
                        emittedAny = true
                        emit(t)
                    }
                }
            }
            if (!emittedAny) {
                throw IllegalStateException("AI returned an empty response. Please try again.")
            }
        } catch (ce: CancellationException) {
            if (ce is TimeoutCancellationException) {
                currentCoroutineContext().ensureActive()
                Log.w(TAG, "Primary model $PRIMARY_MODEL timed out; falling back to $FALLBACK_MODEL", ce)
                streamFallbackPrompt(prompt)
            } else {
                throw ce
            }
        } catch (t: Throwable) {
            currentCoroutineContext().ensureActive()
            if (!emittedAny && isTransientAiFailure(t)) {
                Log.w(TAG, "Primary model $PRIMARY_MODEL failed transiently; falling back to $FALLBACK_MODEL", t)
                streamFallbackPrompt(prompt)
            } else {
                Log.e(TAG, "AI request failed on $PRIMARY_MODEL", t)
                throw t
            }
        }
    }

    private suspend fun kotlinx.coroutines.flow.FlowCollector<String>.streamFallbackPrompt(prompt: String) {
        var emittedFallback = false
        try {
            withTimeout(FALLBACK_TIMEOUT_MS) {
                fallbackModel.generateContentStream(prompt).collect { chunk ->
                    val t = chunk.text
                    if (!t.isNullOrEmpty()) {
                        emittedFallback = true
                        emit(t)
                    }
                }
            }
        } catch (t: Throwable) {
            Log.e(TAG, "Fallback model $FALLBACK_MODEL failed", t)
            throw t
        }
        if (!emittedFallback) {
            throw IllegalStateException("AI returned an empty response. Please try again.")
        }
    }

    private fun downscaleIfNeeded(bitmap: Bitmap, maxDimensionPx: Int): Bitmap {
        val width = bitmap.width
        val height = bitmap.height
        val maxSide = maxOf(width, height)
        if (maxSide <= maxDimensionPx || width <= 0 || height <= 0) return bitmap
        val scale = maxDimensionPx.toFloat() / maxSide.toFloat()
        val targetW = (width * scale).toInt().coerceAtLeast(1)
        val targetH = (height * scale).toInt().coerceAtLeast(1)
        return Bitmap.createScaledBitmap(bitmap, targetW, targetH, true)
    }

    private fun isTransientAiFailure(t: Throwable): Boolean {
        val msg = t.message.orEmpty()
        if (NON_TRANSIENT_HTTP_STATUS_REGEX.containsMatchIn(msg)) {
            return false
        }
        if (t is TimeoutCancellationException || t is RequestTimeoutException || t is QuotaExceededException) {
            return true
        }
        val lower = msg.lowercase()
        val hasTransientCode = TRANSIENT_HTTP_STATUS_REGEX.containsMatchIn(msg)
        val hasTransientPhrase = TRANSIENT_SERVER_ERROR_PHRASES.any { lower.contains(it) }
        return hasTransientCode || hasTransientPhrase || (t is ServerException && (hasTransientCode || hasTransientPhrase))
    }

    fun readableError(t: Throwable): String {
        val msg = t.message.orEmpty()
        val lower = msg.lowercase()
        return when {
            lower.contains("firebaseapp is not initialized") || lower.contains("default firebaseapp") ->
                "Firebase is not configured in this APK (missing google-services.json). Add app/google-services.json to your GitHub repo or set the GOOGLE_SERVICES_JSON secret, then rebuild."
            lower.contains("app check") || lower.contains("403") || lower.contains("permission_denied") || lower.contains("permission denied") ->
                "AI access verification failed (App Check / 403). Confirm the device is online and app verification is configured."
            lower.contains("401") || lower.contains("unauthenticated") ->
                "AI authentication failed (401). Please retry after reopening the app."
            lower.contains("400") || lower.contains("invalid argument") ->
                "AI request was rejected (400): ${msg.take(140).ifBlank { "Invalid request format." }}"
            t is QuotaExceededException || TRANSIENT_HTTP_STATUS_REGEX.containsMatchIn(msg) && msg.contains("429") ||
                lower.contains("resource_exhausted") || lower.contains("quota") ->
                "AI quota temporarily reached. Please wait a moment and tap Retry."
            t is TimeoutCancellationException || t is RequestTimeoutException || lower.contains("deadline exceeded") ->
                "The AI request timed out. Check your connection and tap Retry."
            lower.contains("unable to resolve host") || lower.contains("network") || lower.contains("failed to connect") ->
                "No internet connection. AI features require network access while local reading stays offline."
            else -> msg.ifBlank { "Unable to complete AI request. Please tap Retry." }
        }
    }
}

